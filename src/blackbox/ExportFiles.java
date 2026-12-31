package blackbox;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.SettingsAPI;
import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectMethodCall;

import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

@Patch(target=@ClassMatch(subtype=SettingsAPI.class))
public final class ExportFiles {
    private ExportFiles() {}
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss",Locale.ROOT);
    static final int PART_SIZE=900_000;
    private static final ThreadLocal<String> active=new ThreadLocal<>();

    public static void write(String file,String text) throws IOException {
        active.set(file);
        try {
            Global.getSettings().writeTextFileToCommon(file,text);
        } finally {
            active.remove();
        }
    }

    static String folder(String category,long started,String name) {
        String time=DATE.format(Instant.ofEpochMilli(started).atZone(ZoneId.systemDefault()));
        String base=BlackBox.FOLDER+"/"+category+"/"+time+" - "+name;
        String path=base;
        for (int n=2;exists(path);n++) path=base+" ("+n+")";
        return path+"/";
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

    public static String writeParts(String stem,String tsv) throws IOException {
        int start=0,part=0;
        while (start<tsv.length()) {
            // Leave room under the game's size limit and keep each row in one file.
            int end=Math.min(start+PART_SIZE,tsv.length());
            if (end<tsv.length()) end=tsv.lastIndexOf('\n',end-1)+1;
            if (end<=start) throw new IOException("Single report row exceeds file limit");
            write(stem+String.format(Locale.ROOT,"_part%03d.tsv",++part),tsv.substring(start,end));
            start=end;
        }
        return "saves/common/"+stem+"_part001.tsv through part"+String.format(Locale.ROOT,"%03d",part);
    }

    // Drop only the final suffix on our own exports. Keep the game's temporary file and size checks.
    @RedirectMethodCall(
            target=@MethodMatch(methodName="writeTextFileToCommon",parameterTypes={String.class,String.class}),
            owner=@ClassMatch(type=StringBuilder.class),
            call=@MethodMatch(methodName="append",parameterTypes=String.class))
    public static void append(MethodCallContext context) {
        if (".data".equals(context.getCallArg(0)) && context.getArg(0)==active.get())
            context.setCallArg(0,"");
        context.setResult(context.call());
    }

    @RedirectMethodCall(
            target=@MethodMatch(methodName="fileExistsInCommon",parameterTypes=String.class),
            owner=@ClassMatch(type=StringBuilder.class),
            call=@MethodMatch(methodName="append",parameterTypes=String.class))
    public static void checkPath(MethodCallContext context) {
        append(context);
    }
}
