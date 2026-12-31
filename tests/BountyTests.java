package blackbox;

import com.fs.starfarer.api.*;
import com.fs.starfarer.api.campaign.CampaignClockAPI;
import com.fs.starfarer.api.campaign.SectorAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import org.json.*;
import org.magiclib.bounty.ActiveBounty;
import org.magiclib.bounty.MagicBountyLoader;
import org.magiclib.bounty.MagicBountyCoordinator;
import org.magiclib.bounty.MagicBountySpec;
import java.nio.file.*;
import java.util.*;
import static blackbox.Tests.stub;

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
        job.source_mod_id=null;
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

    static void seeker() throws Exception {
        var previous=MagicBountyLoader.BOUNTIES;
        var jobs=new HashMap<String,MagicBountySpec>();
        var root=Path.of("../SEEKER");
        var defs=Files.isDirectory(root)?data(root):null;
        try {
            MagicBountyLoader.BOUNTIES=jobs;
            Tests.setup(Tests.fleet(true));
            Bounties.reset();
            assert Bounties.find("seeker").isEmpty();
            Tests.setup(Tests.fleet(true),Set.of("SEEKER"));
            assert Bounties.find("seeker").size()==6 && jobs.isEmpty();
            for (var boss:Seeker.values()) {
                var job=job(boss.id);
                job.existing_target_memkey=defs==null?boss.memKey():defs.getJSONObject(boss.id).getString("existing_target_memkey");
                assert Bounties.reader(boss.id,job)==Bounties.Reader.SEEKER;
                if (defs!=null) assert Files.exists(root.resolve("data/variants/"+boss.variant+".variant")):boss.id;
                if (boss!=Seeker.NOVA && boss!=Seeker.DEMETER) jobs.put(boss.id,job);
            }
            assert Opponents.find(Opponents.Category.BOUNTIES,"seeker").size()==6 && jobs.size()==4;
            assert Bounties.find("white dwarf").equals(List.of("SKR_whitedwarf"));
            assert Bounties.find("nova").equals(List.of("SKR_nova"));
            var changed=jobs.get("SKR_rampage");
            changed.job_pick_script="Changed";
            assert Bounties.reader(changed.id,changed)==Bounties.Reader.EXISTING;
            changed.job_pick_script=null;
            changed.existing_target_memkey="$other";
            assert Bounties.reader(changed.id,changed)==Bounties.Reader.EXISTING;
            assert Bounties.reader("SKR_augur",job("SKR_augur"))==Bounties.Reader.MAGICLIB;
            assert Seeker.retinue().size()==20;
            if (defs!=null) for (var variant:Seeker.retinue().keySet())
                assert Files.exists(root.resolve("data/variants/"+variant+".variant")):variant;
        } finally {
            MagicBountyLoader.BOUNTIES=previous;
            Bounties.reset();
        }
        System.out.println("Seeker passed with missing jobs, disabled mod, duplicate targets and changed scripts.");
    }

    static void run() throws Exception {
        installed("AFleetTestingMod","afleettestingmod","AFTMBountyScript",Bounties.Reader.AFTM_ORDO);
        installed("Diable Avionics Original Flavor","diableavionics","DARiseOfTheDamned",Bounties.Reader.DIABLE_DAMNED);
        seeker();
        picker();
        AdversaryTests.run();
    }

    static void picker() throws Exception {
        var previous=MagicBountyLoader.BOUNTIES;
        var jobs=new HashMap<String,MagicBountySpec>();
        var enabled=new HashSet<String>();
        var manager=stub(ModManagerAPI.class,(k,a)->switch(k) {
            case "isModEnabled" -> enabled.contains(a[0]);
            case "getModSpec" -> stub(ModSpecAPI.class,(s,x)->"NSP".equals(a[0])?"Xxarra's Variety Pack (XVP)":a[0]);
            default -> null;
        });
        var player=Tests.fleet(true);
        Tests.setup(player);
        Global.setSettings(stub(SettingsAPI.class,(k,a)->switch(k) {
            case "getModManager" -> manager;
            case "doesVariantExist" -> true;
            case "getBattleSize" -> 400;
            default -> null;
        }));
        try {
            MagicBountyLoader.BOUNTIES=jobs;
            Bounties.reset();
            var sample=job("nsp_new");
            sample.job_name="A new bounty";
            sample.source_mod_id="NSP";
            jobs.put(sample.id,sample);
            assert Bounties.find("").isEmpty();
            enabled.add("NSP");
            assert Bounties.find("xarra").equals(List.of(sample.id));
            assert Bounties.find("XVP").equals(List.of(sample.id));
            assert Bounties.find("gulf").isEmpty();
            var root=Path.of("../Xxarra's Variety Pack (XVP)-0.9-RC2");
            if (Files.isDirectory(root)) {
                var defs=data(root);
                for (var it=defs.keys();it.hasNext();) {
                    var id=it.next().toString();
                    var def=defs.getJSONObject(id);
                    var spec=job(id);
                    spec.job_name=def.getString("job_name");
                    spec.source_mod_id="NSP";
                    spec.job_pick_script=def.optString("job_pick_script",null);
                    spec.existing_target_memkey=def.optString("existing_target_memkey",null);
                    assert Bounties.reader(id,spec)==Bounties.Reader.MAGICLIB:id;
                    assert Files.isRegularFile(root.resolve("data/variants/"+def.getString("fleet_flagship_variant")+".variant")):id;
                    jobs.put(id,spec);
                }
                assert Bounties.find("xvp").size()==defs.length()+1;
                System.out.println("Checked "+defs.length()+" installed XVP bounties.");
            }
            enabled.add("diableavionics");
            for (String id:List.of("diable_gulf","diable_virtuous","diable_signal_lost","diable_damned_diable")) {
                var spec=job(id);
                spec.source_mod_id="diableavionics";
                jobs.put(id,spec);
            }
            assert Bounties.find("").subList(0,5).stream().allMatch(id->id.startsWith("diable_"));
            assert Bounties.find("gulf").containsAll(List.of("diable_gulf",Bounties.GULF_II));
            assert Bounties.find("first relay").equals(List.of(Bounties.GULF_II));
            assert !jobs.containsKey(Bounties.GULF_II);
            assert Bounties.reader(Bounties.GULF_II,null)==Bounties.Reader.GULF_PART_TWO;
            var ctx=new com.fs.starfarer.api.combat.BattleCreationContext(player,null,Tests.fleet(true),null);
            Opponents.configure(Bounties.GULF_II,ctx);
            assert !ctx.aiRetreatAllowed && ctx.enemyDeployAll && ctx.fightToTheLast;
            assert AnswerJump.applies(Bounties.GULF_II) && !AnswerJump.applies("diable_gulf");
            var buttons=new LinkedHashSet<Object>();
            var ui=Tests.picker(buttons);
            assert new ArrayList<>(buttons).subList(0,4).equals(List.of("generate",Opponents.Category.VANILLA,
                    "special",Opponents.Category.BOUNTIES));
            ui.optionSelected("",Opponents.Category.BOUNTIES);
            assert buttons.contains("job/"+Bounties.GULF_II);
            sample.existing_target_memkey="$target";
            MagicBountyCoordinator.addStagedFleet(Tests.fleet(true),sample.existing_target_memkey);
            try {
                ui.optionSelected("","job/"+sample.id);
                assert buttons.containsAll(List.of("fleet/battle","fleet/simulate","fleet/confirm")) && !buttons.contains("fleet/again");
                ui.optionSelected("","fleet/battle");
                assert buttons.contains("start") && !buttons.contains("reroll");
                ui.optionSelected("","fleet/view");
                ui.optionSelected("","browse");
                sample.job_pick_script="unknown_pick_trigger";
                ui.optionSelected("","job/"+sample.id);
                assert buttons.equals(Set.of("fleet/battle","browse")):buttons;
                ui.optionSelected("","fleet/simulate");
                assert !buttons.contains("fleet/clear");
                ui.optionSelected("","fleet/battle");
                assert buttons.contains("start") && buttons.contains("manual");
                acceptedPreview(sample);
            } finally {
                Tests.campaignSettings.remove(MagicBountyCoordinator.STAGED_BOUNTY_FLEETS_KEY);
            }
            enabled.remove("NSP");
            assert Bounties.find("XVP").isEmpty() && Bounties.find("").size()==5;
            enabled.clear();
            assert Bounties.find("").isEmpty();
        } finally {
            MagicBountyLoader.BOUNTIES=previous;
            Bounties.reset();
        }
    }

    private static void acceptedPreview(MagicBountySpec spec) throws Exception {
        var sector=Global.getSector();
        var singleton=MagicBountyCoordinator.class.getDeclaredField("instance");
        singleton.setAccessible(true);
        var original=MagicBountyCoordinator.getInstance();
        var key=MagicBountyCoordinator.class.getDeclaredField("BOUNTIES_MEMORY_KEY");
        key.setAccessible(true);
        String memoryKey=(String)key.get(null);
        var jobs=new HashMap<String,ActiveBounty>();
        var memory=stub(MemoryAPI.class,(k,a)->{
            assert k.equals("get") && a[0].equals(memoryKey);
            return jobs;
        });
        try {
            singleton.set(null,new MagicBountyCoordinator());
            Global.setSector(stub(SectorAPI.class,(k,a)->switch(k) {
                case "getClock" -> stub(CampaignClockAPI.class,(s,x)->null);
                case "getPlayerFleet" -> sector.getPlayerFleet();
                case "getMemoryWithoutUpdate" -> memory;
                case "getPersistentData" -> sector.getPersistentData();
                default -> null;
            }));
            var live=Tests.fleet(true);
            live.getFlagship().getRepairTracker().setCR(.41f);
            var bounty=new ActiveBounty(spec.id,live,live,List.of(),spec);
            jobs.put(spec.id,bounty);
            assert !FleetChoice.prepare(spec.id).canBorrow();
            // Simulate a job already accepted in the save. Never run its pick script.
            var stage=ActiveBounty.class.getDeclaredField("stage");
            stage.setAccessible(true);
            stage.set(bounty,ActiveBounty.Stage.Accepted);
            var choice=FleetChoice.prepare(spec.id);
            assert choice.canBorrow() && !choice.canRegenerate();
            var fleet=choice.fleets().get(0);
            assert fleet!=live && fleet.getFlagship().getRepairTracker().getBaseCR()==.41f;
            fleet.getFleetData().removeFleetMember(fleet.getFlagship());
            assert live.getFlagship()!=null && jobs.get(spec.id)==bounty;
        } finally {
            singleton.set(null,original);
            Global.setSector(sector);
        }
    }
}
