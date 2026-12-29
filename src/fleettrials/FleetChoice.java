package fleettrials;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import java.util.List;
import org.magiclib.bounty.*;

// Keep the fleet from the confirmation screen. Rolling again can change the captains.
record FleetChoice(String id,String label,List<CampaignFleetAPI> fleets,String setup) {
    static FleetChoice prepare(String id) throws Exception {
        String label=Opponents.label(id);
        String setup="";
        if (!Opponents.presets.containsKey(id)) {
            var spec=MagicBountyLoader.BOUNTIES.get(id);
            var method=Bounties.reader(id,spec);
            setup=method.description;
            if (method==Bounties.Reader.SCRIPT_SKIPPED || (method==Bounties.Reader.EXISTING &&
                    spec.job_pick_script!=null && !spec.job_pick_script.isBlank())) {
                // A pick rule can hand out cargo or advance a quest. Only copy a fleet it already finished.
                var coordinator=MagicBountyCoordinator.getInstance();
                var active=coordinator==null?null:coordinator.getActiveBounty(id);
                if (active==null || active.getStage()!=ActiveBounty.Stage.Accepted || active.getFleet()==null
                        || !active.getFleet().isAlive() || active.getFleet().getBattle()!=null)
                    throw new IllegalStateException("This bounty runs "+spec.job_pick_script+" on acceptance. To copy the finished fleet, accept it in a test save and wait until the target is out of combat.");
                return new FleetChoice(id,label,List.of(Fleets.copy(active.getFleet(),1)),"Copied the ships and captains from your active bounty.");
            }
        }
        var fleets=Opponents.snapshot(id);
        if (fleets.isEmpty()) throw new IllegalStateException("The selected fleet is empty.");
        return new FleetChoice(id,label,fleets,setup);
    }

    String summary() {
        int count=0,captains=0,cores=0;
        float dp=0;
        for (var fleet:fleets) for (var ship:fleet.getFleetData().getMembersListCopy()) {
            if (ship.isFighterWing()) continue;
            count++;
            dp+=ship.getDeploymentPointsCost();
            var cap=ship.getCaptain();
            if (cap!=null && !cap.isDefault()) {
                captains++;
                if (cap.getAICoreId()!=null) cores++;
            }
        }
        String crew=captains+(captains==1?" captain":" captains");
        if (cores>0) crew+=" ("+cores+(cores==1?" AI core)":" AI cores)");
        return count+(count==1?" ship":" ships")+"     /     "+Math.round(dp)+" DP     /     "+crew;
    }

    String command() {
        var commander=fleets.get(0).getCommander();
        if (commander==null || commander.isDefault()) return "No admiral. Replacing your campaign fleet puts you at level 1 with no skills.";
        int skills=PlayerFleetSwap.skills(commander.getStats()).size();
        return "Commander     "+commander.getName().getFullName()+"     /     Level "+commander.getStats().getLevel()
                +"     /     "+skills+(skills==1?" skill":" skills");
    }
}
