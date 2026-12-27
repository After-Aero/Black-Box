package fleettrials;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.characters.*;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import java.util.*;

final class Fleets {
    private Fleets() {}

    static PersonAPI person(PersonAPI from) {
        if (from==null) throw new IllegalArgumentException("Required character is unavailable in this save");
        var p = Global.getFactory().createPerson();
        var n = from.getName();
        p.setName(new FullName(n.getFirst(),n.getLast(),n.getGender()));
        if (from.getFaction()!=null) p.setFaction(from.getFaction().getId());
        p.setRankId(from.getRankId());
        p.setPostId(from.getPostId());
        p.setPortraitSprite(from.getPortraitSprite());
        p.setVoice(from.getVoice());
        p.setAICoreId(from.getAICoreId());
        p.setPersonality(from.getPersonalityAPI().getId());
        from.getTags().forEach(p::addTag);
        if (from.getMemoryWithoutUpdate().getBoolean("$virtuous")) p.getMemoryWithoutUpdate().set("$virtuous",true);
        if (from.getMemoryWithoutUpdate().getBoolean(Adversary.EXCEPTIONAL))
            p.getMemoryWithoutUpdate().set(Adversary.EXCEPTIONAL,true);
        var stats = p.getStats();
        stats.resetSkills();
        stats.setLevel(from.getStats().getLevel());
        stats.setXP(from.getStats().getXP());
        for (var skill: from.getStats().getSkillsCopy())
            if (skill.getLevel()>0) stats.setSkillLevel(skill.getSkill().getId(),skill.getLevel());
        stats.setPoints(from.getStats().getPoints());
        return p;
    }

    static ShipVariantAPI variant(ShipVariantAPI source) {
        var v = source.clone();
        if (source.getStationModules()!=null) for (String slot:source.getModuleSlots()) {
            var module=source.getModuleVariant(slot);
            if (module!=null) v.setModuleVariant(slot,variant(module));
        }
        return v;
    }

    // Retain each component's stats fleet, as RC10 does when allies join a campaign battle.
    static CampaignFleetAPI opponent(List<CampaignFleetAPI> templates,Map<String,Integer> groups) {
        return side(templates,groups,1);
    }

    static CampaignFleetAPI side(List<CampaignFleetAPI> templates,Map<String,Integer> groups,int side) {
        groups.clear();
        if (templates.size()==1) return copy(templates.get(0),side);
        var first=templates.get(0);
        var combined=Global.getFactory().createEmptyFleet(first.getFaction().getId(),first.getName(),true);
        var data=combined.getFleetData();
        data.setOnlySyncMemberLists(true);
        var anchor=Global.getSector().getPlayerFleet();
        combined.setContainingLocation(anchor.getContainingLocation());
        combined.setLocation(anchor.getLocation().x,anchor.getLocation().y);
        combined.setName(first.getName());
        first.getTags().forEach(combined::addTag);
        int index=0;
        for(var template:templates) {
            var part=copy(template,side);
            index++;
            if(index==1) {
                combined.setCommander(part.getCommander());
                combined.setMemory(part.getMemoryWithoutUpdate());
            }
            var flag=part.getFlagship();
            combined.getCargo().addCrew(part.getCargo().getCrew());
            for(var ship:part.getFleetData().getMembersListCopy()) {
                ship.setFleetCommanderForStats(part.getCommander(),part.getFleetData());
                data.addFleetMember(ship);
                ship.setFlagship(index==1 && ship==flag,false);
                ship.setAlly(false);
                if (groups.put(ship.getId(),index)!=null) throw new IllegalStateException("Duplicate member ID");
            }
        }
        combined.setInflated(true);
        combined.forceSync();
        combined.updateCounts();
        if(data.getMembersListCopy().size()!=groups.size()) throw new IllegalStateException("Incomplete enemy roster");
        return combined;
    }

    // Only the fresh fleet receives updates. Never add it to a location's entity list.
    static CampaignFleetAPI copy(CampaignFleetAPI source, int side) {
        var factory = Global.getFactory();
        var fleet = factory.createEmptyFleet(source.getFaction().getId(),source.getName(),true);
        fleet.setName(source.getName());
        var anchor=Global.getSector().getPlayerFleet();
        fleet.setContainingLocation(anchor.getContainingLocation());
        fleet.setLocation(anchor.getLocation().x,anchor.getLocation().y);
        fleet.setFacing(source.getFacing());
        source.getTags().forEach(fleet::addTag);
        if (source.isStationMode()) fleet.setStationMode(true);
        if (side==1) {
            var mem=source.getMemoryWithoutUpdate();
            for (String k: new ArrayList<>(mem.getKeys())) {
                Object val=mem.get(k);
                if (val instanceof Boolean || val instanceof Number || val instanceof String)
                    fleet.getMemoryWithoutUpdate().set(k,val);
            }
        }
        var members=new ArrayList<>(source.getFleetData().getMembersListCopy());
        boolean commandShuttle=side==0 && source==anchor && source.getFlagship()!=null && PlayerFleetSwap.shuttle(source.getFlagship());
        if (side==0) members.removeIf(PlayerFleetSwap::shuttle);
        if (members.isEmpty()) throw new IllegalArgumentException("This fleet is empty");
        Map<PersonAPI,PersonAPI> people=new IdentityHashMap<>();
        // Uncommanded Threat and Dweller fleets use RC10's default commander.
        var commander=source.getCommander();
        if (commander!=null && !commander.isDefault())
            fleet.setCommander(people.computeIfAbsent(commander,Fleets::person));
        FleetDataAPI data=fleet.getFleetData();
        data.setForceNoSync(true);
        Map<FleetMemberAPI,FleetMemberAPI> copies=new LinkedHashMap<>();
        try {
            if (source.hasTag(Adversary.APPLIED)) {
                // Adversary replaces captains on the ships. The generated officer pool can be stale.
                for (var member:members) {
                    var p=member.getCaptain();
                    if (p==null || p.isDefault() || p.isAICore() || p.getAICoreId()!=null || people.containsKey(p)) continue;
                    data.addOfficer(people.computeIfAbsent(p,Fleets::person));
                }
            } else {
                for (var officer:source.getFleetData().getOfficersCopy()) {
                    var p=people.computeIfAbsent(officer.getPerson(),Fleets::person);
                    data.addOfficer(p);
                    var added=data.getOfficerData(p);
                    if (added!=null) added.setActivated(officer.isActivated());
                }
            }
            for (var m:members) {
                var ship=factory.createFleetMember(m.getType(),variant(m.getVariant()));
                ship.setOwner(side);
                ship.setShipName(m.getShipName());
                ship.setSpriteOverride(m.getSpriteOverride());
                ship.setPersonalityOverride(m.getPersonalityOverride());
                ship.getRepairTracker().setMothballed(m.isMothballed());
                ship.getStatus().setHullFraction(m.getStatus().getHullFraction());
                data.addFleetMember(ship);
                copies.put(m,ship);
            }
            for (var m:members) {
                var ship=copies.get(m);
                ship.setFlagship(m==source.getFlagship() || (commandShuttle && PlayerFleetSwap.wasLead(m)),false);
                var officer=m.getCaptain();
                if (officer!=null && !officer.isDefault())
                    ship.setCaptain(people.computeIfAbsent(officer,Fleets::person));
            }
        } finally { data.setForceNoSync(false); }
        fleet.getCargo().addCrew(source.getCargo().getCrew());
        fleet.setInflated(true);
        fleet.forceSync();
        fleet.updateCounts();
        for (var m:members) {
            var ship=copies.get(m);
            ship.getRepairTracker().setCR(m.getRepairTracker().getBaseCR());
            if (ship.getVariant()==m.getVariant() || (m.getCaptain()!=null && !m.getCaptain().isDefault()
                    && ship.getCaptain()!=people.get(m.getCaptain())))
                throw new IllegalStateException("Could not preserve loadout or captain for "+m.getShipName());
        }
        return fleet;
    }
}
