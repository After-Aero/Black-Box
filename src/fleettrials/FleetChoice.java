package fleettrials;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import java.util.List;
import org.magiclib.bounty.*;

// Hold the exact roll shown on the confirmation screen, including custom captains.
record FleetChoice(String id,String label,List<CampaignFleetAPI> fleets,String setup) {
    static FleetChoice prepare(String id) throws Exception {
        String label=Opponents.label(id);
        String setup="";
        if (!Opponents.presets.containsKey(id)) {
            var spec=MagicBountyLoader.BOUNTIES.get(id);
            if (Adversary.supports(id,spec.job_pick_script)) setup="Adversary officer assignments and commander changes applied.";
            else if (Bounties.authored(id) || Bounties.crewRule(id,spec)) setup="Diable encounter setup applied.";
            else if (Bounties.ordo(id,spec)) setup="A Fleet Testing Mod Ordo.";
            else if (spec.job_pick_script!=null && !spec.job_pick_script.isBlank()) {
                // Arbitrary acceptance rules can transfer cargo or advance quests. Read their result only.
                var coordinator=MagicBountyCoordinator.getInstance();
                var active=coordinator==null?null:coordinator.getActiveBounty(id);
                if (active==null || active.getStage()!=ActiveBounty.Stage.Accepted || active.getFleet()==null
                        || !active.getFleet().isAlive() || active.getFleet().getBattle()!=null)
                    throw new IllegalStateException("This job uses "+spec.job_pick_script+
                            ". Accept it first in a test save so Fleet Trials can read the assigned officers.");
                return new FleetChoice(id,label,List.of(Fleets.copy(active.getFleet(),1)),"Using the accepted bounty's current ships and captains.");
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
        return count+" ships, "+Math.round(dp)+" DP. "+captains+" assigned captains including "+cores+" AI cores.";
    }

    String command() {
        var commander=fleets.get(0).getCommander();
        if (commander==null || commander.isDefault()) return "No admiral. Campaign replacement clears player skills.";
        return "Commander     "+commander.getName().getFullName()+"     /     Level "+commander.getStats().getLevel()
                +"     /     "+PlayerFleetSwap.skills(commander.getStats()).size()+" skills";
    }
}
