package fleettrials;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import org.json.JSONObject;

import java.io.IOException;
import java.util.*;

final class SavedFleets {
    static final String FORMAT="fleet-trials-save-1";
    static final String DIRECTORY=Trials.FOLDER+"/Fleets/";
    private static final String INDEX=DIRECTORY+"index";
    private static final String PREFIX="saved/";

    // Keep 0.5.0 fleets playable if the old folder is still there.
    private static String existing(String name) {
        var settings=Global.getSettings();
        if (settings.fileExistsInCommon(DIRECTORY+name)) return DIRECTORY+name;
        String old="FleetTrials/Fleets/"+name;
        return settings.fileExistsInCommon(old)?old:null;
    }

    private static JSONObject index() throws Exception {
        String path=existing("index");
        return path==null?new JSONObject():new JSONObject(Global.getSettings().readTextFileFromCommon(path));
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
            if (!valid(name) || row==null || existing(name)==null) continue;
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
        var entries=index();
        var settings=Global.getSettings();
        String name=bundle.key();
        int n=1;
        while (entries.has(name) || existing(name)!=null) name=bundle.key()+"_"+(++n);
        if (n>1) title+=" ("+n+")";
        settings.writeTextFileToCommon(DIRECTORY+name,bundle.json());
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
        String path=valid(name)?existing(name):null;
        if (path==null) throw new IOException("Couldn't find "+name+".data in saves/common/"+DIRECTORY);
        var file=new JSONObject(Global.getSettings().readTextFileFromCommon(path));
        if (!FORMAT.equals(file.optString("format")) || file.getString("name").isBlank()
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
