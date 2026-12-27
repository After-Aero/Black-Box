package fleettrials;

import com.fs.starfarer.api.*;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.characters.*;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.fleet.*;
import org.json.JSONObject;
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

    static void setup(JSONObject profiles) {
        Global.setSettings(stub(SettingsAPI.class,(k,a)->switch(k) {
            case "getModManager" -> stub(ModManagerAPI.class,(s,x)->s.equals("isModEnabled") && x[0].equals("adversary"));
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
        var root=Path.of("../Adversary");
        if (!Files.isDirectory(root)) return;
        var profiles=new JSONObject(Files.readString(root.resolve(Adversary.OFFICERS)).replaceAll("(?m)#.*$",""));
        setup(profiles);
        int jobs=0,checked=0;
        assert !Adversary.supports("adversary_LuddicPath_Missile","OtherPicked");
        for (var line:Files.readAllLines(root.resolve("data/campaign/rules.csv"))) {
            if (!line.contains(",AdversaryBountyPick ")) continue;
            var fields=line.split(",");
            String id=fields[3].split(" +")[1];
            assert Adversary.supports(id,fields[1]):id;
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
        assert jobs==28 && checked==67;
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
            var enemy=Fleets.opponent(List.of(template),new HashMap<>());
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
        System.out.println("Adversary passed: "+jobs+" jobs, "+checked+" profiles, 29 elite missile officers on each of two fresh copies.");
    }
}
