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
        return settings.fileExistsInCommon(INDEX)?new JSONObject(settings.readTextFileFromCommon(INDEX)):new JSONObject();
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
            String detail=n+" active ship"+(n==1?"":"s")+". Same loadouts, officers and readiness every fight.   /   "+name+".data";
            list.add(new Opponents.Preset(PREFIX+name,Opponents.Category.SAVED,row.getString("name"),detail,1,0,null,null));
        }
        list.sort(Comparator.comparing(Opponents.Preset::label,String.CASE_INSENSITIVE_ORDER));
        Opponents.presets.values().removeIf(p->p.category()==Opponents.Category.SAVED);
        list.forEach(Opponents::add);
    }

    static String save(String title,FleetExport.Bundle bundle,int ships) throws Exception {
        var archive=new JSONObject();
        archive.put("format",FORMAT);
        archive.put("name",title);
        archive.put("id",bundle.key());
        archive.put("ships",ships);
        archive.put("files",bundle.files());
        String json=archive.toString(2);
        if (json.getBytes(StandardCharsets.UTF_8).length>990000) json=archive.toString(0);
        if (json.getBytes(StandardCharsets.UTF_8).length>990000)
            throw new IOException("Fleet exceeds Starsector's 1 MB limit. Try a smaller fleet.");

        var entries=index();
        var settings=Global.getSettings();
        String name=bundle.key();
        int n=1;
        while (entries.has(name) || settings.fileExistsInCommon(DIRECTORY+name)) name=bundle.key()+"_"+(++n);
        if (n>1) title+=" ("+n+")";
        settings.writeTextFileToCommon(DIRECTORY+name,json);
        register(entries,name,title,ships);
        return name;
    }

    static void addFile(String input) throws Exception {
        String name=input.strip().replaceFirst("[.]data$","");
        if (!valid(name)) throw new IOException("Enter just the filename, without the folder.");
        var entries=index();
        var file=read(name);
        if (entries.has(name)) throw new IOException("Already listed. Search for "+name+" instead.");
        register(entries,name,file.getString("name"),file.getInt("ships"));
    }

    private static void register(JSONObject entries,String name,String title,int ships) throws Exception {
        entries.put(name,new JSONObject().put("name",title).put("ships",ships));
        try {
            Global.getSettings().writeTextFileToCommon(INDEX,entries.toString(0));
        } catch (Exception e) {
            throw new IOException("Couldn't update Saved fleets. Keep "+name+".data and import it by filename.",e);
        }
    }

    private static JSONObject read(String name) throws Exception {
        var settings=Global.getSettings();
        if (!valid(name) || !settings.fileExistsInCommon(DIRECTORY+name))
            throw new IOException("Couldn't find "+name+".data in saves/common/"+DIRECTORY);
        var file=new JSONObject(settings.readTextFileFromCommon(DIRECTORY+name));
        String format=file.optString("format");
        // Saved fleets from 0.5.0 use the same roster with a different format prefix.
        boolean legacy=format.matches("fleet-[a-z]+-save-1") && file.optString("id").startsWith("tt_");
        if ((!FORMAT.equals(format) && !legacy) || file.getString("name").isBlank()
                || file.getString("name").length()>60 || file.getInt("ships")<1
                || !file.getJSONObject("files").getJSONObject("Source/officers.json").has("crew"))
            throw new IOException("Choose a file made with Save fleet.");
        return file;
    }

    static CampaignFleetAPI load(String id) throws Exception {
        var file=read(id.substring(PREFIX.length()));
        return new FleetReader(file.getJSONObject("files")).fleet(file.getString("name"),file.getInt("ships"));
    }
}
