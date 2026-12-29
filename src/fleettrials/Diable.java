package fleettrials;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.characters.FullName;
import com.fs.starfarer.api.impl.campaign.ids.MemFlags;
import com.fs.starfarer.api.impl.campaign.ids.Ranks;
import com.fs.starfarer.campaign.StarSystem;
import diable.campaign.rulecmd.DARiseOfTheDamned;
import diable.scripts.campaign.fleets.DAFleetBuilder;
import diable.scripts.campaign.gulf.DiableGulfBountyFleetFactory;
import diable.scripts.campaign.gulf.DiableGulfPart2Intel;
import diable.scripts.campaign.lastline.LastLineGuardian;
import diable.scripts.world.DiableavionicsGen;
import org.magiclib.bounty.*;
import org.magiclib.util.MagicCampaign;
import java.util.ArrayList;

// Keep Diable's classes here so the picker also opens without the mod.
final class Diable {
    static boolean hasGulfII() {
        var settings=Global.getSettings();
        return settings.getModManager().isModEnabled("diableavionics")
                && settings.doesVariantExist("diableavionics_gulf2_coanda")
                && settings.doesVariantExist(DiableGulfPart2Intel.STATION_VARIANT);
    }

    static CampaignFleetAPI gulfII() throws Exception {
        // The encounter spawner also removes the old defenders from the campaign.
        var fleet=DAFleetBuilder.create("gulf_part2");
        fleet.getCommander().getMemoryWithoutUpdate().set(Adversary.EXCEPTIONAL,true);
        fleet.getMemoryWithoutUpdate().set(DiableGulfPart2Intel.DEFENDER_MEMKEY,true);
        fleet.getMemoryWithoutUpdate().set(MemFlags.FLEET_FIGHT_TO_THE_LAST,true);
        return fleet;
    }

    static void applyCrewRule(String id, CampaignFleetAPI fleet, MagicBountySpec spec) throws Exception {
        DAFleetBuilder.configure(fleet, fleet.getCommander(), id, "", spec.target_level, spec.target_skills);
    }

    static CampaignFleetAPI damned(String id, MagicBountySpec spec) throws Exception {
        var fleet=Bounties.build(spec);
        DARiseOfTheDamned.configureFleet(new ActiveBounty(id,fleet,fleet,new ArrayList<>(),spec));
        return fleet;
    }

    static CampaignFleetAPI create(String id) throws Exception {
        switch (id) {
            case "diable_signal_lost":
                return DiableavionicsGen.createSignalLostFleet();
            case "diable_gulf":
                return DiableGulfBountyFleetFactory.createFleet();
            case "diable_virtuous":
                // Give the patrol an anchor off the campaign map.
                var system = new StarSystem("The Trials");
                var anchor=system.createToken(0,0);
                var captain=MagicCampaign.createCaptainBuilder("diableavionics")
                        .setFirstName("Subject").setLastName("71").setPortraitId("da_subject71")
                        .setGender(FullName.Gender.ANY).setRankId(Ranks.SPECIAL_AGENT)
                        .setPostId(Ranks.POST_UNKNOWN).setLevel(10).setEliteSkillsOverride(10).create();
                captain.getMemoryWithoutUpdate().set("$virtuous",true);
                var fleet=LastLineGuardian.spawn(anchor,captain);
                fleet.getMemoryWithoutUpdate().set(MemFlags.FLEET_FIGHT_TO_THE_LAST,true);
                return fleet;
            default: throw new IllegalArgumentException(id);
        }
    }
}
