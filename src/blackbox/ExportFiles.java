package blackbox;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.SettingsAPI;
import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectMethodCall;

import java.io.IOException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.spi.FileSystemProvider;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

@Patch(target=@ClassMatch(subtype=SettingsAPI.class))
public final class ExportFiles {
    private ExportFiles() {}
    private static final String ROOT=BlackBox.FOLDER+" Files/";
    static final String REPORTS=ROOT+"Battle Reports/";
    static final String SAVED=ROOT+"Saved Fleets/";
    static final String IMPORTED=ROOT+"Imported Fleets/";
    static final String MODDING=ROOT+"Files for Modders/";
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss",Locale.ROOT);
    static final int PART_SIZE=900_000;
    private static final ThreadLocal<String> active=new ThreadLocal<>();

    static String location(String path) {
        return (path.startsWith(ROOT)?"mods/":"saves/common/")+path;
    }

    public static Folder reports(long started,String title) {
        return new Folder(REPORTS,BlackBox.FOLDER+"/Reports/",started,title);
    }

    static Folder fleet(long started,String title) {
        return new Folder(MODDING,BlackBox.FOLDER+"/Exports/",started,title);
    }

    // One destination for the whole export, including later clicks on DCR's export button.
    public static final class Folder {
        private String path, fallback;

        private Folder(String root,String backup,long started,String title) {
            String name=DATE.format(Instant.ofEpochMilli(started).atZone(ZoneId.systemDefault()))+" - "+title;
            fallback=backup+name;
            try {
                path=unique(root+name);
            } catch (RuntimeException error) {
                useCommon(error);
            }
        }

        private static String unique(String base) {
            String path=base;
            for (int n=2;exists(path);n++) path=base+" ("+n+")";
            return path+"/";
        }

        String path() { return path; }
        public String location() { return ExportFiles.location(path); }

        private void useCommon(Exception error) {
            path=unique(fallback);
            fallback=null;
            Global.getLogger(BlackBox.class).warn("Export folder unavailable. Saving in "+location(),error);
        }

        public void write(String name,String text) throws IOException {
            try {
                try {
                    writeFile(path+name,text);
                } catch (IOException | RuntimeException error) {
                    if (fallback==null) throw error;
                    useCommon(error);
                    writeFile(path+name,text);
                }
                fallback=null;
                // RC10 only logs a failed rename, even when the previous file is still there.
                if (!exists(path+name) || exists(path+name+".inprogress")) throw new IOException("File replacement failed");
            } catch (IOException | RuntimeException error) {
                throw new IOException("Could not write "+name.substring(name.lastIndexOf('/')+1)+".",error);
            }
        }

        public String writeParts(String stem,String tsv) throws IOException {
            int start=0,part=0;
            while (start<tsv.length()) {
                // Leave room under the game's size limit and keep each row in one file.
                int end=Math.min(start+PART_SIZE,tsv.length());
                if (end<tsv.length()) end=tsv.lastIndexOf('\n',end-1)+1;
                if (end<=start) throw new IOException("Single report row exceeds file limit");
                write(stem+String.format(Locale.ROOT,"_part%03d.tsv",++part),tsv.substring(start,end));
                start=end;
            }
            return location()+stem+"_part001.tsv through part"+String.format(Locale.ROOT,"%03d",part);
        }
    }

    static void writeFile(String file,String text) throws IOException {
        active.set(file);
        try {
            Global.getSettings().writeTextFileToCommon(file,text);
        } finally {
            active.remove();
        }
    }

    static String readFile(String file) throws IOException {
        active.set(file);
        try {
            return Global.getSettings().readTextFileFromCommon(file);
        } finally {
            active.remove();
        }
    }

    static void deleteFile(String file) {
        active.set(file);
        try {
            Global.getSettings().deleteTextFileFromCommon(file);
        } finally {
            active.remove();
        }
    }

    static void prepareImports() throws IOException {
        if (exists(IMPORTED)) return;
        // RC10 makes the parent folder on the first write. The player supplies the first fleet.
        String temp=IMPORTED+".create-"+System.nanoTime();
        writeFile(temp,"");
        deleteFile(temp);
    }

    // SettingsAPI reads a named file but can't tell us which ones the player dropped here.
    static Map<String,String> incoming() throws IOException {
        prepareImports();
        var folder=Path.of(modsDirectory(),IMPORTED);
        var disk=FileSystemProvider.installedProviders().get(0);
        var files=new TreeMap<String,String>();
        try (var contents=disk.newDirectoryStream(folder,p->true)) {
            for (var entry:contents) {
                String name=entry.getFileName().toString();
                if (name.startsWith(".") || !name.endsWith(".data")) continue;
                String stem=name.substring(0,name.length()-5);
                try {
                    var info=disk.readAttributes(entry,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
                    if (!info.isRegularFile()) continue;
                    files.put(stem,info.size()>1_048_576?null:info.size()+"@"+info.lastModifiedTime());
                } catch (IOException error) {
                    files.put(stem,null);
                }
            }
        }
        return files;
    }

    static String label(String name,int max) {
        String s=name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]+"," ").replaceAll("\\.{2,}"," ").replaceAll("\\s+"," ").strip();
        // Leave room for both names, the date and a part number on Windows and UTF-8 filesystems.
        int end=Math.min(s.length(),max);
        if (end>0 && Character.isHighSurrogate(s.charAt(end-1))) end--;
        s=s.substring(0,end).replaceFirst("[ .]+$","");
        return s.isBlank()?"Fleet":s;
    }

    static boolean exists(String path) {
        active.set(path);
        try {
            return Global.getSettings().fileExistsInCommon(path);
        } finally {
            active.remove();
        }
    }

    // The launcher gives us the installed folder, which can include a version number.
    private static String modsDirectory() {
        var mod=Global.getSettings().getModManager().getModSpec("aero_black_box");
        if (mod==null) throw new IllegalStateException("Could not locate the mods folder.");
        return modsDirectory(mod.getPath());
    }

    static String modsDirectory(String install) {
        int separator=Math.max(install.lastIndexOf('/'),install.lastIndexOf('\\'));
        if (separator<0 || separator==install.length()-1)
            throw new IllegalStateException("Could not locate the mods folder.");
        return install.substring(0,separator+1);
    }

    // RC10 reads the .inprogress file if the last index write didn't finish.
    @RedirectMethodCall(
            target=@MethodMatch(methodName="writeTextFileToCommon",parameterTypes={String.class,String.class}),
            owner=@ClassMatch(type=StringBuilder.class),
            call=@MethodMatch(methodName="append",parameterTypes=String.class))
    public static void append(MethodCallContext context) {
        String file=active.get();
        if (file!=null && file==context.getArg(0)) {
            Object part=context.getCallArg(0);
            if (".data".equals(part)) context.setCallArg(0,"");
            else if (".data.inprogress".equals(part)) context.setCallArg(0,".inprogress");
            else if (part==file && file.startsWith(ROOT)) {
                StringBuilder path=context.getInferredCallReceiver();
                if (!path.toString().endsWith("/common/"))
                    throw new IllegalStateException("Could not locate the mods folder.");
                path.replace(0,path.length(),modsDirectory());
            }
        }
        context.setResult(context.call());
    }

    @RedirectMethodCall(
            target=@MethodMatch(methodName="fileExistsInCommon",parameterTypes=String.class),
            owner=@ClassMatch(type=StringBuilder.class),
            call=@MethodMatch(methodName="append",parameterTypes=String.class))
    public static void checkPath(MethodCallContext context) {
        append(context);
    }

    @RedirectMethodCall(
            target=@MethodMatch(methodName="readTextFileFromCommon",parameterTypes=String.class),
            owner=@ClassMatch(type=StringBuilder.class),
            call=@MethodMatch(methodName="append",parameterTypes=String.class))
    public static void readPath(MethodCallContext context) {
        append(context);
    }

    @RedirectMethodCall(
            target=@MethodMatch(methodName="deleteTextFileFromCommon",parameterTypes=String.class),
            owner=@ClassMatch(type=StringBuilder.class),
            call=@MethodMatch(methodName="append",parameterTypes=String.class))
    public static void deletePath(MethodCallContext context) {
        append(context);
    }
}
