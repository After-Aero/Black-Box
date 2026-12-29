package fleettrials;

import com.fs.starfarer.api.*;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.characters.*;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.fleet.*;
import org.json.*;
import org.magiclib.bounty.MagicBountyLoader;
import java.nio.file.*;
import java.util.*;
import static fleettrials.Tests.stub;

final class AdversaryTests {
    static PersonAPI pilot() {
        var skills=new HashMap<String,Float>();
        var memory=new HashMap<Object,Object>();
        int[] level={1};
        String[] personality={"steady"},core={null};
        var stats=stub(MutableCharacterStatsAPI.class,(k,a)->switch(k) {
            case "getCommandPoints" -> new MutableStat(5);
            case "getLevel" -> level[0];
            case "setLevel" -> level[0]=(int)a[0];
            case "getSkillLevel" -> skills.getOrDefault(a[0],0f);
            case "setSkillLevel" -> skills.put((String)a[0],(float)a[1]);
            case "getSkillsCopy" -> skills.entrySet().stream().map(e ->
                stub(MutableCharacterStatsAPI.SkillLevelAPI.class,(s,x)->switch(s) {
                    case "getLevel" -> e.getValue();
                    case "getSkill" -> stub(SkillSpecAPI.class,(name,args)->name.equals("getId")?e.getKey():null);
                    default -> null;
                })).toList();
            default -> null;
        });
        var mem=stub(MemoryAPI.class,(k,a)->switch(k) {
            case "set" -> memory.put(a[0],a[1]);
            case "getBoolean" -> memory.get(a[0]);
            default -> null;
        });
        return stub(PersonAPI.class,(k,a)->switch(k) {
            case "getStats" -> stats;
            case "getName" -> new FullName("Test","Pilot",FullName.Gender.ANY);
            case "getMemoryWithoutUpdate" -> mem;
            case "getPersonalityAPI" -> stub(PersonalityAPI.class,(s,x)->personality[0]);
            case "setPersonality" -> personality[0]=(String)a[0];
            case "setAICoreId" -> core[0]=(String)a[0];
            case "getAICoreId" -> core[0];
            default -> null;
        });
    }

    static void setup(JSONObject profiles,JSONArray rules) {
        Bounties.reset();
        Global.setSettings(stub(SettingsAPI.class,(k,a)->switch(k) {
            case "getModManager" -> stub(ModManagerAPI.class,(s,x)->s.equals("isModEnabled") && Set.of("adversary","afleettestingmod").contains(x[0]));
            case "loadCSV" -> {
                assert a[0].equals(PickRules.PATH);
                yield rules;
            }
            case "loadJSON" -> {
                assert a[0].equals(Adversary.OFFICERS) && a[1].equals("adversary");
                yield profiles;
            }
            default -> null;
        }));
        Global.setSector(stub(SectorAPI.class,(k,a)->switch(k) {
            case "getPlayerFleet" -> Tests.fleet(true);
            case "getFaction" -> stub(FactionAPI.class,(s,x)->s.equals("createRandomPerson")?pilot():null);
            case "getPluginPicker" -> stub(PluginPickerAPI.class,(s,x)->stub(AICoreOfficerPlugin.class,(m,y)->{
                assert m.equals("createPerson") && x[0].equals(y[0]);
                var p=pilot();
                p.setAICoreId((String)y[0]);
                p.getStats().setSkillLevel("impact_mitigation",2);
                return p;
            }));
            default -> null;
        }));
        Global.setFactory(stub(FactoryAPI.class,(k,a)->switch(k) {
            case "createEmptyFleet" -> Tests.fleet(false);
            case "createPerson" -> pilot();
            case "createFleetMember" -> Tests.member((ShipVariantAPI)a[1],null);
            default -> null;
        }));
    }

    static FleetMemberAPI add(CampaignFleetAPI fleet,String hull,boolean flagship) {
        PersonAPI[] captain={flagship?fleet.getCommander():pilot()};
        var base=Tests.member(Tests.variant(),null);
        var mods=new LinkedHashSet<String>();
        var variant=stub(ShipVariantAPI.class,(k,a)->switch(k) {
            case "clone" -> Tests.variant();
            case "getSMods" -> mods;
            case "addPermaMod" -> mods.add((String)a[0]);
            default -> null;
        });
        String[] name={hull};
        var member=stub(FleetMemberAPI.class,(k,a)->switch(k) {
            case "isFlagship" -> flagship;
            case "getHullId" -> hull;
            case "getShipName" -> name[0];
            case "setShipName" -> name[0]=(String)a[0];
            case "getCaptain" -> captain[0];
            case "setCaptain" -> captain[0]=(PersonAPI)a[0];
            case "getVariant" -> variant;
            case "getHullSpec" -> stub(ShipHullSpecAPI.class,(s,x)->null);
            case "getRepairTracker" -> base.getRepairTracker();
            case "getStatus" -> base.getStatus();
            case "getType" -> FleetMemberType.SHIP;
            default -> null;
        });
        fleet.getFleetData().addFleetMember(member);
        return member;
    }

    static CampaignFleetAPI roster() {
        var fleet=Tests.fleet(false);
        var commander=pilot();
        fleet.setCommander(commander);
        for (String skill:List.of("officer_training","crew_training","hull_restoration"))
            commander.getStats().setSkillLevel(skill,1);
        add(fleet,"flagship",true);
        return fleet;
    }

    static void run() throws Exception {
        discovery();
        missileCopies();
        installed();
    }

    private static void discovery() throws Exception {
        var rules=CDL.toJSONArray("""
            id,trigger,conditions,script
            incoming,Renamed,,AdversaryBountyPick    adversary_New
            #disabled,Renamed,,Other
            duplicate,Conflict,,AdversaryBountyPick adversary_New
            duplicate2,Conflict,,Unrelated
            conditional,Conditional,$flag,AdversaryBountyPick adversary_New
            broken,Broken,,AdversaryBountyPick adversary_Broken
            empty,Empty,,AdversaryBountyPick adversary_Empty
            missing,Missing,,AdversaryBountyPick adversary_Missing
            other,NewPrefix,,AdversaryBountyPick new_job
            ordo,Fifth,,AFTMBountyScript afleettestingmod_Ordo_5
            """);
        var defs=new JSONObject("""
            {"adversary_New":{"escort":{"officer_level":4,"officer_faction":"hegemony","officer_skills":{"helmsmanship":2}}},
             "adversary_Empty":{}, "adversary_Broken":{"escort":{"officer_skills":[]}}}
            """);
        defs.put("new_job",defs.getJSONObject("adversary_New"));
        setup(defs,rules);
        String id="adversary_New";
        var job=BountyTests.job(id);
        assert Bounties.reader(id,job)==Bounties.Reader.MAGICLIB;
        for (String invalid:List.of("Conflict","Conditional","Missing","BadTrigger","AdversaryNewPicked")) {
            job.job_pick_script=invalid;
            assert Bounties.reader(id,job)==Bounties.Reader.SCRIPT_SKIPPED;
        }
        for (String key:List.of("Broken","Empty","Missing"))
            assert !Adversary.supports("adversary_"+key,key);
        job.job_pick_script="Renamed";
        assert Bounties.reader(id,job)==Bounties.Reader.ADVERSARY_OFFICERS;
        var other=BountyTests.job("new_job");
        other.job_pick_script="NewPrefix";
        assert Bounties.reader(other.id,other)==Bounties.Reader.ADVERSARY_OFFICERS;
        var previous=MagicBountyLoader.BOUNTIES;
        try {
            MagicBountyLoader.BOUNTIES=Map.of(id,job,other.id,other);
            assert Bounties.find("adversary_new").equals(List.of(id));
            assert Bounties.find("").size()==2;
        } finally { MagicBountyLoader.BOUNTIES=previous; }
        var fleet=roster();
        var ship=add(fleet,"escort",false);
        Adversary.apply(id,fleet);
        assert ship.getCaptain().getStats().getSkillLevel("helmsmanship")==2;
        assert fleet.getCommanderStats().getSkillLevel("officer_training")==1;
        assert fleet.getCommanderStats().getSkillLevel("hull_restoration")==1;
        job.existing_target_memkey="$live";
        assert Bounties.reader(id,job)==Bounties.Reader.EXISTING;
        job.existing_target_memkey=null;
        job.job_pick_script="Fifth";
        assert Bounties.reader("afleettestingmod_Ordo_5",job)==Bounties.Reader.AFTM_ORDO;
        assert Bounties.reader("afleettestingmod_Ordo_1",job)==Bounties.Reader.SCRIPT_SKIPPED;
        setup(defs,new JSONArray());
        assert !Adversary.supports(id,"Renamed");
        System.out.println("New jobs, renamed triggers, invalid rules, isolated bad profiles and save reload passed.");
    }

    private static void installed() throws Exception {
        var root=Path.of("../Adversary");
        if (!Files.isDirectory(root)) return;
        var profiles=new JSONObject(Files.readString(root.resolve(Adversary.OFFICERS)).replaceAll("(?m)#.*$",""));
        var data=BountyTests.data(root);
        var rules=BountyTests.rules(root,"AdversaryBountyPick");
        setup(profiles,rules);
        int jobs=0,checked=0;
        for (var entries=data.keys();entries.hasNext();) {
            String id=(String)entries.next();
            String trigger=data.getJSONObject(id).optString("job_pick_script");
            if (trigger.isBlank() || !profiles.has(id)) continue;
            assert Adversary.supports(id,trigger):id;
            jobs++;
            var fleet=roster();
            var defs=profiles.getJSONObject(id);
            for (var keys=defs.keys();keys.hasNext();) add(fleet,(String)keys.next(),false);
            var unlisted=add(fleet,"unlisted",false);
            var mars=id.equals("adversary_Event_Horizon")?add(fleet,"onslaught_xiv",false):null;
            Adversary.apply(id,fleet);
            new SwapTests().compare(id,Fleets.copy(fleet,1));
            assert fleet.getFlagship().getCaptain()==fleet.getCommander();
            if (id.startsWith("adversary_Station_")) assert Fleets.copy(fleet,1).isStationMode();
            if (mars!=null) {
                assert mars.getShipName().equals("Mars") && mars.getCaptain().getStats().getLevel()==14;
                assert mars.getCaptain().getStats().getSkillLevel("missile_specialization")==2;
                assert unlisted.getCaptain().getStats().getLevel()==10;
                assert Fleets.person(mars.getCaptain()).getMemoryWithoutUpdate().getBoolean(Adversary.EXCEPTIONAL);
                continue;
            }
            assert unlisted.getCaptain()==null;
            if (id.equals("adversary_Remnant_Plus_Plus")) assert fleet.getCommanderStats().getSkillLevel("crew_training")==0;
            for (var m:fleet.getFleetData().getMembersListCopy()) {
                if (m.isFlagship() || m==unlisted) continue;
                var profile=defs.getJSONObject(m.getHullId());
                var p=Fleets.person(m.getCaptain());
                assert p.getStats().getLevel()==profile.getInt("officer_level");
                assert Objects.equals(p.getAICoreId(),profile.optString("officer_aiCoreId",null));
                assert p.getPersonalityAPI().getId().equals(profile.optString("officer_personality","steady"));
                var skills=profile.getJSONObject("officer_skills");
                for (var keys=skills.keys();keys.hasNext();) {
                    String skill=(String)keys.next();
                    assert p.getStats().getSkillLevel(skill)==skills.getInt(skill):id+" "+skill;
                }
                checked++;
            }
        }
        assert jobs>0 && checked>0;
        System.out.println("Installed Adversary passed: "+jobs+" jobs, "+checked+" profiles.");
    }

    private static void missileCopies() throws Exception {
        var defs=new JSONObject("""
            {"adversary_LuddicPath_Missile":{
                "venture_p":{"officer_level":6,"officer_faction":"luddic_path","officer_skills":{"missile_specialization":2,"point_defense":2}},
                "manticore_luddic_path":{"officer_personality":"reckless","officer_level":6,"officer_faction":"luddic_path","officer_skills":{"missile_specialization":2}},
                "brawler_pather":{"officer_personality":"reckless","officer_level":6,"officer_faction":"luddic_path","officer_skills":{"missile_specialization":2}}
            }}
            """);
        setup(defs,CDL.toJSONArray("id,trigger,conditions,script\npd,Pick,,AdversaryBountyPick adversary_LuddicPath_Missile\n"));
        assert Adversary.supports("adversary_LuddicPath_Missile","Pick");
        var pd=roster();
        for (int i=0;i<13;i++) {
            add(pd,"venture_p",false);
            add(pd,"manticore_luddic_path",false);
        }
        for (int i=0;i<3;i++) add(pd,"brawler_pather",false);
        Adversary.apply("adversary_LuddicPath_Missile",pd);
        var template=Fleets.copy(pd,1);
        new SwapTests().compare("adversary_LuddicPath_Missile",template);
        var seen=new HashSet<PersonAPI>();
        for (int i=0;i<2;i++) {
            var enemy=Fleets.side(List.of(template),new HashMap<>(),1);
            assert enemy.hasTag(Adversary.APPLIED);
            assert enemy.getCommanderStats().getSkillLevel("officer_training")==0;
            assert enemy.getCommanderStats().getSkillLevel("hull_restoration")==0;
            assert enemy.getCommanderStats().getSkillLevel("crew_training")==1;
            int steady=0,elitePD=0;
            for (var m:enemy.getFleetData().getMembersListCopy()) {
                if (m.isFlagship()) continue;
                var p=m.getCaptain();
                assert seen.add(p) && p.getStats().getLevel()==6;
                assert p.getStats().getSkillLevel("missile_specialization")==2;
                if (p.getPersonalityAPI().getId().equals("steady")) steady++;
                if (p.getStats().getSkillLevel("point_defense")==2) elitePD++;
            }
            assert steady==13 && elitePD==13 && seen.size()==29*(i+1);
        }
        System.out.println("Adversary passed: 29 elite missile officers on each of two fresh copies.");
    }
}
