package blackbox;

import blackbox.BatchReport.Hull;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import java.util.*;
import org.magiclib.bounty.*;

// Keep the preview intact. Each fight gets its own disposable copies.
record FleetChoice(String id,String label,List<CampaignFleetAPI> fleets,String setup,boolean canBorrow,boolean canRegenerate) {
    FleetChoice(String id,String label,List<CampaignFleetAPI> fleets,String setup) {
        this(id,label,fleets,setup,true,false);
    }

    static FleetChoice prepare(String id) throws Exception {
        String label=Opponents.label(id);
        var preset=Opponents.presets.get(id);
        if (preset!=null) return new FleetChoice(id,label,Opponents.snapshot(id),preset.description(),
                true,preset.category()!=Opponents.Category.SAVED);

        var spec=MagicBountyLoader.BOUNTIES.get(id);
        var method=Bounties.reader(id,spec);
        boolean existing=method==Bounties.Reader.EXISTING;
        boolean scripted=method==Bounties.Reader.SCRIPT_SKIPPED ||
                (existing && spec.job_pick_script!=null && !spec.job_pick_script.isBlank());
        String setup=method.description;
        if (scripted) {
            // Acceptance scripts can hand out cargo or advance quests. Only borrow a finished fleet.
            // MagicLib 1.6.4's getActiveBounty() also cleans up expired jobs. Browsing must leave them alone.
            var memory=Global.getSector().getMemoryWithoutUpdate();
            var jobs=memory==null?null:memory.get("$MagicBounties_active_bounties");
            if (jobs instanceof Map<?,?> map && map.get(id) instanceof ActiveBounty active
                    && active.getStage()==ActiveBounty.Stage.Accepted && active.getFleet()!=null
                    && active.getFleet().isAlive() && active.getFleet().getBattle()==null)
                return new FleetChoice(id,label,List.of(Fleets.copy(active.getFleet(),1)),
                        "These ships and captains come from your active bounty.");
            setup="Opponent only. Black Box skips "+spec.job_pick_script+". Some officers or refits may be missing. "
                    +"To use this fleet yourself, accept the bounty in a test save and wait until the target is out of combat.";
        }
        if ((method==Bounties.Reader.ADVERSARY || method==Bounties.Reader.ADVERSARY_OFFICERS)
                && Global.getSettings().getModManager().isModEnabled("second_in_command"))
            setup+=" No Second-in-Command preset in this fight.";
        return new FleetChoice(id,label,Opponents.snapshot(id),setup,!scripted,!existing);
    }

    String roster() {
        var counts=new LinkedHashMap<Hull,Integer>();
        for (var fleet:fleets) for (var ship:fleet.getFleetData().getMembersListCopy()) {
            if (ship.isFighterWing()) continue;
            var hull=ship.getHullSpec();
            String id=hull==null?ship.getHullId():hull.getHullId();
            counts.merge(new Hull(0,hull==null?ship.getShipName():hull.getHullName(),id),1,Integer::sum);
        }
        var names=new StringJoiner(", ");
        var collisions=Hull.collisions(counts.keySet());
        counts.forEach((hull,n)->names.add((n==1?"":n+"x ")+hull.label(collisions)));
        return names.toString();
    }

    static int dp(CampaignFleetAPI fleet) {
        float dp=0;
        for (var ship:fleet.getFleetData().getMembersListCopy())
            if (!ship.isFighterWing()) dp+=ship.getDeploymentPointsCost();
        return Math.round(dp);
    }

    String name() { return name(id,label); }

    // A generated label includes the DP of the initial roll. Refits can change it.
    private static String name(String id,String label) {
        return id!=null && id.startsWith("generated/") ? label.replaceFirst(" / [0-9]+ DP$","") : label;
    }

    static String campaignName() {
        String borrowed=PlayerFleetSwap.current();
        if (borrowed!=null) return name(PlayerFleetSwap.currentId(),borrowed);
        var flagship=Global.getSector().getPlayerFleet().getFlagship();
        String name=flagship==null || PlayerFleetSwap.shuttle(flagship)?null:flagship.getShipName();
        return name==null || name.isBlank()?"Campaign fleet":"Campaign fleet / "+name;
    }

    String summary() { return summary(fleets,false); }

    static String summary(List<CampaignFleetAPI> fleets,boolean playerSide) {
        int count=0,captains=0,cores=0;
        float dp=0;
        for (var fleet:fleets) for (var ship:fleet.getFleetData().getMembersListCopy()) {
            if (ship.isFighterWing() || (playerSide && PlayerFleetSwap.shuttle(ship))) continue;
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

    PersonAPI commander() {
        var commander=fleets.get(0).getCommander();
        return commander==null || commander.isDefault()?null:commander;
    }

    String command() {
        var commander=commander();
        if (commander==null) return "No admiral.";
        int skills=PlayerFleetSwap.skills(commander.getStats()).size();
        return (fleets.size()>1?"Lead commander     ":"Commander     ")+commander.getName().getFullName()+"     /     Level "+commander.getStats().getLevel()
                +"     /     "+skills+(skills==1?" skill":" skills");
    }

    String admiralSkills() {
        var commander=commander();
        if (commander==null) return "None";
        var names=new StringJoiner(", ").setEmptyValue("None");
        for (var skill:commander.getStats().getSkillsCopy())
            if (skill.getLevel()>0 && skill.getSkill().isAdmiralSkill()) names.add(skill.getSkill().getName());
        return names.toString();
    }
}
