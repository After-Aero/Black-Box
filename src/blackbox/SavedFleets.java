package blackbox;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

final class SavedFleets {
    static final String FORMAT="black-box-save-1";
    private static final String INDEX=ExportFiles.SAVED+"Fleet Index.json";
    private static final String PREFIX="saved/";
    private static final String IMPORT="imported/";
    private static final Pattern NAME=Pattern.compile("[\\p{L}\\p{M}\\p{N}_() .'-]{1,150}");

    private static JSONObject index() throws Exception {
        String text=ExportFiles.readFile(INDEX);
        if ((text==null || text.isEmpty()) && !ExportFiles.exists(INDEX) && !ExportFiles.exists(INDEX+".inprogress"))
            return new JSONObject();
        return new JSONObject(text);
    }

    private static boolean valid(String name) {
        return NAME.matcher(name).matches() && !name.isBlank() && !name.equalsIgnoreCase("index")
                && !name.startsWith(".") && !name.endsWith(".") && !name.contains("..");
    }

    static boolean imported(String id) {
        return id!=null && id.startsWith(PREFIX+IMPORT);
    }

    // Both folders can hold bb_echo.data. The index keeps the two entries separate.
    private static String nameOf(String key) {
        return key.startsWith(IMPORT)?key.substring(IMPORT.length()):key;
    }

    private static String path(String key) {
        return (key.startsWith(IMPORT)?ExportFiles.IMPORTED:ExportFiles.SAVED)+nameOf(key)+".data";
    }

    static String refresh() throws Exception {
        var entries=index();
        String warning=null;
        try {
            warning=syncImports(entries);
        } catch (Exception error) {
            Global.getLogger(BlackBox.class).warn("Could not refresh Imported Fleets",error);
            entries=index();
            warning="Couldn't update imported fleets. Check folder permissions and try again.";
        }
        var list=new ArrayList<Opponents.Preset>();
        for (var it=entries.keys();it.hasNext();) {
            String key=(String)it.next();
            var row=entries.optJSONObject(key);
            if (!valid(nameOf(key)) || row==null || !ExportFiles.exists(path(key))) continue;
            int n=row.optInt("ships");
            if (n<1 || row.optString("name").isBlank()) continue;
            String detail=n+" active ship"+(n==1?"":"s")+". Same loadouts, officers and base CR every fight.   /   "+nameOf(key)+".data";
            list.add(new Opponents.Preset(PREFIX+key,Opponents.Category.SAVED,row.getString("name"),detail,1,0,null,null));
        }
        list.sort(Comparator.comparing(Opponents.Preset::label,String.CASE_INSENSITIVE_ORDER));
        Opponents.presets.values().removeIf(p->p.category()==Opponents.Category.SAVED);
        list.forEach(Opponents::add);
        return warning;
    }

    record Saved(String name,String title) {}

    private static Set<String> filenames(JSONObject entries) {
        var names=new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        for (var it=entries.keys();it.hasNext();) names.add((String)it.next());
        return names;
    }

    private static Set<String> titles(JSONObject entries) {
        var titles=new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        for (var it=entries.keys();it.hasNext();) {
            var row=entries.optJSONObject((String)it.next());
            if (row!=null) titles.add(row.optString("name"));
        }
        return titles;
    }

    private static String version(String title,int number) {
        if (number==1) return title;
        String suffix=" ("+number+")";
        int end=Math.min(title.length(),60-suffix.length());
        if (end>0 && Character.isHighSurrogate(title.charAt(end-1))) end--;
        return title.substring(0,end).stripTrailing()+suffix;
    }

    static Saved save(String title,FleetExport.Bundle bundle,int ships) throws Exception {
        var entries=index();
        var names=filenames(entries);
        var titles=titles(entries);
        String name=bundle.key(),label=title;
        for (int n=2;names.contains(name) || titles.contains(label) || ExportFiles.exists(path(name));n++) {
            name=bundle.key()+"_"+n;
            label=version(title,n);
        }
        var archive=new JSONObject();
        archive.put("format",FORMAT);
        archive.put("name",label);
        archive.put("id",name);
        archive.put("ships",ships);
        archive.put("files",bundle.files());
        String json=archive.toString(2);
        if (json.getBytes(StandardCharsets.UTF_8).length>990000) json=archive.toString(0);
        if (json.getBytes(StandardCharsets.UTF_8).length>990000)
            throw new IOException("Fleet exceeds Starsector's 1 MB limit. Try a smaller fleet.");

        write(path(name),json);
        register(entries,name,label,ships);
        return new Saved(name,label);
    }

    private static String syncImports(JSONObject entries) throws Exception {
        var incoming=ExportFiles.incoming();
        boolean changed=false;
        // Deleting Echo (2) shouldn't renumber Echo (3).
        for (var it=entries.keys();it.hasNext();) {
            String key=(String)it.next();
            if (!key.startsWith(IMPORT)) continue;
            String name=nameOf(key);
            String stamp=incoming.get(name);
            var row=entries.optJSONObject(key);
            if (stamp!=null && row!=null && stamp.equals(row.optString("stamp"))) {
                incoming.remove(name);
            } else {
                it.remove();
                changed=true;
            }
        }
        if (!changed && incoming.isEmpty()) return null;
        var names=filenames(entries);
        var titles=titles(entries);
        var skipped=new ArrayList<String>();
        for (var item:incoming.entrySet()) {
            String name=item.getKey(),key=IMPORT+name;
            String stamp=item.getValue();
            JSONObject file;
            try {
                file=stamp==null || names.contains(key)?null:parse(contents(key));
            } catch (Exception error) {
                file=null;
            }
            if (file==null) {
                skipped.add(name+".data");
                continue;
            }
            String title=file.getString("name"),label=title;
            for (int n=2;!titles.add(label);n++) label=version(title,n);
            entries.put(key,new JSONObject().put("name",label).put("ships",file.getInt("ships")).put("stamp",stamp));
            names.add(key);
            changed=true;
        }
        if (changed) write(INDEX,entries.toString(0));
        if (skipped.isEmpty()) return null;
        if (skipped.size()==1) return "Couldn't import "+skipped.get(0)+".";
        return "Couldn't import "+skipped.size()+" files, including "+skipped.get(0)+".";
    }

    private static void write(String file,String text) throws IOException {
        try {
            ExportFiles.writeFile(file,text);
            if (!ExportFiles.exists(file) || ExportFiles.exists(file+".inprogress")
                    || !text.equals(ExportFiles.readFile(file).strip())) throw new IOException("File replacement failed");
        } catch (IOException | RuntimeException e) {
            throw new IOException("Couldn't write "+ExportFiles.location(file)+". Check folder permissions.",e);
        }
    }

    private static void register(JSONObject entries,String key,String title,int ships) throws Exception {
        entries.put(key,new JSONObject().put("name",title).put("ships",ships));
        try {
            write(INDEX,entries.toString(0));
        } catch (Exception e) {
            throw new IOException("Couldn't update Fleet Index.json. Your file is still in "+ExportFiles.location(path(key))+".",e);
        }
    }

    private static String contents(String key) throws IOException {
        if (!valid(nameOf(key))) throw new IOException("Choose a saved fleet.");
        String file=path(key);
        if (!ExportFiles.exists(file)) throw new IOException("Couldn't find "+ExportFiles.location(file)+".");
        return ExportFiles.readFile(file);
    }

    private static JSONObject parse(String json) throws Exception {
        var file=new JSONObject(json);
        String format=file.optString("format");
        // Saved fleets from 0.5.0 use the same roster with a different format prefix.
        boolean legacy=format.matches("fleet-[a-z]+-save-1") && file.optString("id").startsWith("tt_");
        if ((!FORMAT.equals(format) && !legacy) || file.getString("name").isBlank()
                || file.getString("name").length()>60 || file.getInt("ships")<1
                || !file.getJSONObject("files").getJSONObject("Source/officers.json").has("crew"))
            throw new IOException("Choose a fleet .data file saved by Black Box.");
        return file;
    }

    // Keep only the selected archive. A file can be replaced while its preview is open.
    static final class Selection {
        final String id,name,title;
        private final String key;
        private final String original;
        private final JSONObject file;

        Selection(String id) throws Exception {
            if (!id.startsWith(PREFIX)) throw new IOException("Choose a saved fleet.");
            this.id=id;
            key=id.substring(PREFIX.length());
            name=nameOf(key);
            original=contents(key);
            file=parse(original);
            title=file.getString("name");
        }

        CampaignFleetAPI load() throws Exception {
            return new FleetReader(file.getJSONObject("files")).fleet(title,file.getInt("ships"));
        }

        String location() {
            return ExportFiles.location(path(key));
        }

        void check() throws IOException {
            if (!original.equals(contents(key)))
                throw new IOException("The saved fleet changed. Open it again before deleting it.");
        }

        void confirm() throws Exception {
            var entries=index();
            if (entries.optJSONObject(key)==null) throw new IOException("This fleet is no longer listed.");
            for (var it=entries.keys();it.hasNext();) {
                String other=(String)it.next();
                if (other.equalsIgnoreCase(key) && !other.equals(key))
                    throw new IOException("Two filenames differ only by case. Check "+name+".data and "+nameOf(other)+".data.");
            }
            check();
            String previous=entries.toString(0);
            entries.remove(key);
            write(INDEX,entries.toString(0));
            try {
                check();
                ExportFiles.deleteFile(path(key));
                if (ExportFiles.exists(path(key)))
                    throw new IOException("Couldn't delete "+name+".data.");
            } catch (Exception e) {
                write(INDEX,previous);
                throw e;
            }
        }
    }
}
