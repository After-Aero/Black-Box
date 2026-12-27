package fleettrials;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.characters.FullName;
import com.fs.starfarer.api.impl.campaign.ids.MemFlags;
import com.fs.starfarer.campaign.StarSystem;
import diable.campaign.rulecmd.DARiseOfTheDamned;
import diable.campaign.rulecmd.DAConfigureBounty;
import diable.scripts.campaign.gulf.DiableGulfBountyFleetFactory;
import diable.scripts.campaign.lastline.DiableLastLineFleetFactory;
import diable.scripts.campaign.signallost.DiableSignalLostFleetFactory;
import org.magiclib.bounty.*;
import org.magiclib.util.MagicCampaign;
import com.fs.starfarer.api.impl.campaign.ids.Ranks;
import java.util.ArrayList;

// Loaded only for the corresponding Diable Avionics jobs.
final class Diable {
    static boolean hasCrewRule(String id, String trigger) {
        return DAConfigureBounty.supports(id, trigger);
    }

    static void applyCrewRule(String id, CampaignFleetAPI fleet, MagicBountySpec spec) throws Exception {
        DAConfigureBounty.configure(id, fleet, spec);
    }

    static CampaignFleetAPI create(String id, MagicBountySpec spec) throws Exception {
        switch (id) {
            case "diable_signal_lost":
                return DiableSignalLostFleetFactory.createFleet();
            case "diable_gulf":
                return DiableGulfBountyFleetFactory.createFleet();
            case "diable_virtuous":
                // This factory needs a location. Never register the scratch system with the sector.
                var system = new StarSystem("Fleet Trials");
                var anchor=system.createToken(0,0);
                var captain=MagicCampaign.createCaptainBuilder("diableavionics")
                        .setFirstName("Subject").setLastName("71").setPortraitId("da_subject71")
                        .setGender(FullName.Gender.ANY).setRankId(Ranks.SPECIAL_AGENT)
                        .setPostId(Ranks.POST_UNKNOWN).setLevel(10).setEliteSkillsOverride(10).create();
                captain.getMemoryWithoutUpdate().set("$virtuous",true);
                var fleet=DiableLastLineFleetFactory.createFleet(anchor,captain);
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
