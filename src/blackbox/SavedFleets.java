package blackbox;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class SavedFleets {
    static final String FORMAT="black-box-save-1";
    static final String DIRECTORY=BlackBox.FOLDER+"/Fleets/";
    private static final String INDEX=DIRECTORY+"index";
    private static final String PREFIX="saved/";

    private static JSONObject index() throws Exception {
        var settings=Global.getSettings();
        // RC10 can still read index.data.inprogress when the final rename was interrupted.
        String text=settings.readTextFileFromCommon(INDEX);
        if ((text==null || text.isEmpty()) && !settings.fileExistsInCommon(INDEX)) return new JSONObject();
        return new JSONObject(text);
    }

    private static boolean valid(String name) {
        return name.matches("[a-zA-Z0-9_-]{1,100}") && !name.equalsIgnoreCase("index");
    }

    static void refresh() throws Exception {
        var entries=index();
        var list=new ArrayList<Opponents.Preset>();
        for (var it=entries.keys();it.hasNext();) {
            String name=(String)it.next();
            var row=entries.optJSONObject(name);
            if (!valid(name) || row==null || !Global.getSettings().fileExistsInCommon(DIRECTORY+name)) continue;
            int n=row.optInt("ships");
            if (n<1 || row.optString("name").isBlank()) continue;
            String detail=n+" active ship"+(n==1?"":"s")+". Same loadouts, officers and base CR every fight.   /   "+name+".data";
            list.add(new Opponents.Preset(PREFIX+name,Opponents.Category.SAVED,row.getString("name"),detail,1,0,null,null));
        }
        list.sort(Comparator.comparing(Opponents.Preset::label,String.CASE_INSENSITIVE_ORDER));
        Opponents.presets.values().removeIf(p->p.category()==Opponents.Category.SAVED);
        list.forEach(Opponents::add);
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
        var settings=Global.getSettings();
        String name=bundle.key(),label=title;
        for (int n=2;names.contains(name) || titles.contains(label) || settings.fileExistsInCommon(DIRECTORY+name);n++) {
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

        settings.writeTextFileToCommon(DIRECTORY+name,json);
        if (!json.equals(contents(name).strip())) throw new IOException("Could not verify "+name+".data.");
        register(entries,name,label,ships);
        return new Saved(name,label);
    }

    static String addFile(String input) throws Exception {
        String name=input.strip().replaceFirst("(?i)[.]data$","");
        if (!valid(name)) throw new IOException("Enter just the filename, without the folder.");
        var entries=index();
        if (filenames(entries).contains(name)) throw new IOException("Already listed. Search for "+name+" instead.");
        var file=parse(contents(name));
        var titles=titles(entries);
        String title=file.getString("name"),label=title;
        for (int n=2;titles.contains(label);n++) label=version(title,n);
        register(entries,name,label,file.getInt("ships"));
        return name;
    }

    private static void writeIndex(String text) throws IOException {
        var settings=Global.getSettings();
        settings.writeTextFileToCommon(INDEX,text);
        if (!settings.fileExistsInCommon(INDEX) || !text.equals(settings.readTextFileFromCommon(INDEX).strip()))
            throw new IOException("Couldn't update Saved fleets. The fleet file is still there.");
    }

    private static void register(JSONObject entries,String name,String title,int ships) throws Exception {
        entries.put(name,new JSONObject().put("name",title).put("ships",ships));
        try {
            writeIndex(entries.toString(0));
        } catch (Exception e) {
            throw new IOException("Couldn't update Saved fleets. Keep "+name+".data and import it by filename.",e);
        }
    }

    private static String contents(String name) throws IOException {
        var settings=Global.getSettings();
        if (!valid(name) || !settings.fileExistsInCommon(DIRECTORY+name))
            throw new IOException("Couldn't find "+name+".data in saves/common/"+DIRECTORY);
        return settings.readTextFileFromCommon(DIRECTORY+name);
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
        final String name,title;
        private final String original;
        private final JSONObject file;

        Selection(String id) throws Exception {
            if (!id.startsWith(PREFIX)) throw new IOException("Choose a saved fleet.");
            name=id.substring(PREFIX.length());
            original=contents(name);
            file=parse(original);
            title=file.getString("name");
        }

        CampaignFleetAPI load() throws Exception {
            return new FleetReader(file.getJSONObject("files")).fleet(title,file.getInt("ships"));
        }

        void check() throws IOException {
            if (!original.equals(contents(name)))
                throw new IOException("The saved fleet changed. Open it again before deleting it.");
        }

        void confirm() throws Exception {
            var entries=index();
            if (entries.optJSONObject(name)==null) throw new IOException("This fleet is no longer listed.");
            for (var it=entries.keys();it.hasNext();) {
                String other=(String)it.next();
                if (other.equalsIgnoreCase(name) && !other.equals(name))
                    throw new IOException("Two filenames differ only by case. Check "+name+".data and "+other+".data.");
            }
            check();
            var settings=Global.getSettings();
            String previous=entries.toString(0);
            entries.remove(name);
            writeIndex(entries.toString(0));
            try {
                check();
                settings.deleteTextFileFromCommon(DIRECTORY+name);
                if (settings.fileExistsInCommon(DIRECTORY+name))
                    throw new IOException("Couldn't delete "+name+".data.");
            } catch (Exception e) {
                writeIndex(previous);
                throw e;
            }
        }
    }
}
