package fleettrials;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.characters.FullName;
import com.fs.starfarer.api.impl.campaign.ids.MemFlags;
import com.fs.starfarer.api.impl.campaign.ids.Ranks;
import com.fs.starfarer.campaign.StarSystem;
import diable.campaign.rulecmd.DARiseOfTheDamned;
import diable.scripts.campaign.fleets.DAFleetBuilder;
import diable.scripts.campaign.gulf.DiableGulfBountyFleetFactory;
import diable.scripts.campaign.lastline.LastLineGuardian;
import diable.scripts.world.DiableavionicsGen;
import org.magiclib.bounty.*;
import org.magiclib.util.MagicCampaign;
import java.util.ArrayList;

// Loaded only for the corresponding Diable Avionics jobs.
final class Diable {
    static void applyCrewRule(String id, CampaignFleetAPI fleet, MagicBountySpec spec) throws Exception {
        DAFleetBuilder.configure(fleet, fleet.getCommander(), id, "", spec.target_level, spec.target_skills);
    }

    static CampaignFleetAPI create(String id, MagicBountySpec spec) throws Exception {
        switch (id) {
            case "diable_signal_lost":
                return DiableavionicsGen.createSignalLostFleet();
            case "diable_gulf":
                return DiableGulfBountyFleetFactory.createFleet();
            case "diable_virtuous":
                //keep the patrol out of the campaign
                var system = new StarSystem("Fleet Trials");
                var anchor=system.createToken(0,0);
                var captain=MagicCampaign.createCaptainBuilder("diableavionics")
                        .setFirstName("Subject").setLastName("71").setPortraitId("da_subject71")
                        .setGender(FullName.Gender.ANY).setRankId(Ranks.SPECIAL_AGENT)
                        .setPostId(Ranks.POST_UNKNOWN).setLevel(10).setEliteSkillsOverride(10).create();
                captain.getMemoryWithoutUpdate().set("$virtuous",true);
                var fleet=LastLineGuardian.spawn(anchor,captain);
                fleet.getMemoryWithoutUpdate().set(MemFlags.FLEET_FIGHT_TO_THE_LAST,true);
                return fleet;
            case "diable_damned_tania":
            case "diable_damned_diable":
                var damned=Bounties.build(spec);
                var job=new ActiveBounty(id,damned,damned,new ArrayList<>(),spec);
                DARiseOfTheDamned.configureFleet(job);
                return damned;
            default: throw new IllegalArgumentException(id);
        }
    }
}
