package fleettrials;

import com.fs.starfarer.api.*;
import org.json.*;
import org.magiclib.bounty.MagicBountySpec;
import java.nio.file.*;
import java.util.Map;
import static fleettrials.Tests.stub;

final class BountyTests {
    static MagicBountySpec job(String id) throws Exception {
        var ctor=MagicBountySpec.class.getConstructors()[0];
        Object[] args=new Object[ctor.getParameterCount()];
        for(int i=0;i<args.length;i++) {
            var t=ctor.getParameterTypes()[i];
            if(t==int.class) args[i]=0;
            if(t==float.class) args[i]=0f;
            if(t==boolean.class) args[i]=false;
            if(t==String.class) args[i]="test";
        }
        var job=(MagicBountySpec)ctor.newInstance(args);
        job.id=id;
        job.job_pick_script=null;
        job.existing_target_memkey=null;
        job.target_skills=Map.of();
        return job;
    }

    static JSONObject data(Path root) throws Exception {
        var path=root.resolve("data/config/modFiles/magicBounty_data.json");
        return new JSONObject(Files.readString(path).replaceAll("(?m)#.*$",""));
    }

    static JSONArray rules(Path root,String command) throws Exception {
        var lines=Files.readAllLines(root.resolve(PickRules.PATH));
        // The game parses the CSV. These fixtures need only the single-line pick rules.
        var direct=lines.stream().filter(line->line.contains(","+command+" ")).toList();
        return CDL.toJSONArray(lines.get(0)+"\n"+String.join("\n",direct)+"\n");
    }

    static void installed(String folder,String mod,String command,Bounties.Reader expected) throws Exception {
        var root=Path.of("..",folder);
        if (!Files.isDirectory(root)) return;
        var rows=rules(root,command);
        var defs=data(root);
        Bounties.reset();
        Global.setSettings(stub(SettingsAPI.class,(k,a)->switch(k) {
            case "getModManager" -> stub(ModManagerAPI.class,(s,x)->s.equals("isModEnabled") && x[0].equals(mod));
            case "loadCSV" -> {
                assert a[0].equals(PickRules.PATH) && a[1].equals(mod);
                yield rows;
            }
            default -> null;
        }));
        int jobs=0;
        for (int i=0;i<rows.length();i++) {
            var row=rows.getJSONObject(i);
            String id=row.getString("script").strip().split("\\s+")[1];
            if (!defs.has(id)) continue;
            var job=job(id);
            job.job_pick_script=defs.getJSONObject(id).getString("job_pick_script");
            assert Bounties.reader(id,job)==expected:id;
            jobs++;
        }
        assert jobs>0;
        if (expected==Bounties.Reader.DIABLE_DAMNED) {
            for (String id:java.util.List.of("diable_gulf","diable_virtuous","diable_signal_lost")) {
                if (!defs.has(id)) continue;
                var job=job(id);
                job.existing_target_memkey=defs.getJSONObject(id).getString("existing_target_memkey");
                assert Bounties.reader(id,job)==Bounties.Reader.DIABLE_FACTORY:id;
            }
        }
        System.out.println("Installed "+mod+" pick rules passed: "+jobs+".");
    }

    static void run() throws Exception {
        installed("AFleetTestingMod","afleettestingmod","AFTMBountyScript",Bounties.Reader.AFTM_ORDO);
        installed("Diable Avionics Original Flavor","diableavionics","DARiseOfTheDamned",Bounties.Reader.DIABLE_DAMNED);
        AdversaryTests.run();
    }
}
