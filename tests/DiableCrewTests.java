package fleettrials;

import com.fs.starfarer.api.*;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.characters.*;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import org.json.JSONObject;
import org.magiclib.bounty.MagicBountySpec;
import java.util.*;

import static fleettrials.Tests.stub;

final class DiableCrewTests {
    static void run() throws Exception {
        String id="da_trial";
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
        job.job_pick_script="DAFleetPicked_"+id;
        job.existing_target_memkey=null;
        job.target_skills=Map.of();
        var definition=new JSONObject("""
            {"officers":{"gunner":{"level":2,"skills":{"point_defense":2}}},
              "ships":[{"variant":"haze_so","officer":null},
                       {"variant":"haze","officer":"gunner"},
                       {"variant":"haze","officer":null}]}
            """);
        boolean[] enabled={false};
        Global.setSettings(stub(SettingsAPI.class,(s,a)->switch(s) {
            case "getModManager" -> stub(ModManagerAPI.class,(k,v)->k.equals("isModEnabled") && enabled[0]);
            case "getSkillSpec" -> stub(SkillSpecAPI.class,(k,v)->null);
            case "loadJSON" -> {
                assert a[0].equals("data/config/fleets/"+id+".json") && a[1].equals("diableavionics");
                yield definition;
            }
            default -> null;
        }));
        assert !Bounties.crewRule(id,job);
        enabled[0]=true;
        assert Bounties.crewRule(id,job) && !Bounties.crewRule("different_job",job);
        job.existing_target_memkey="$existing";
        assert !Bounties.crewRule(id,job);
        job.existing_target_memkey=null;
        var source=Tests.fleet(true);
        var faction=stub(FactionAPI.class,(s,a)->s.equals("createRandomPerson")?AdversaryTests.pilot():null);
        for(String variant:List.of("haze","haze_so","haze")) {
            var v=stub(ShipVariantAPI.class,(s,a)->s.equals("getHullVariantId")?variant:null);
            source.getFleetData().addFleetMember(Tests.member(v,AdversaryTests.pilot()));
        }
        var fleet=stub(CampaignFleetAPI.class,(s,a)->switch(s) {
            case "getFleetData" -> source.getFleetData();
            case "getFlagship" -> source.getFlagship();
            case "getCommander" -> source.getCommander();
            case "getFaction" -> faction;
            default -> null;
        });
        Global.setSector(stub(SectorAPI.class,(s,a)->{throw new AssertionError("Unexpected campaign access "+s);}));
        Diable.applyCrewRule(id,fleet,job);
        List<FleetMemberAPI> ships=fleet.getFleetData().getMembersListCopy();
        assert ships.get(1).getCaptain().getStats().getSkillLevel("point_defense")==2;
        assert ships.get(2).getCaptain()==null && ships.get(3).getCaptain()==null;
        assert ships.get(0)==source.getFlagship();
        System.out.println("Diable crew rule, optional mod, persistent target exclusion and disposable fleet checks passed.");
    }
}
