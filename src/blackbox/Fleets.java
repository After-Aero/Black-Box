package blackbox;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.characters.*;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.loading.VariantSource;
import java.util.*;

final class Fleets {
    private Fleets() {}

    // Finish the refits without notifying campaign listeners about a fleet that only exists here.
    static void inflatePreview(CampaignFleetAPI fleet) {
        if (fleet.isInflated() || fleet.getInflater()==null) return;
        fleet.getInflater().inflate(fleet);
        fleet.setInflated(true);
    }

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
        String mult=AICoreOfficerPlugin.AUTOMATED_POINTS_MULT;
        if (from.getAICoreId()!=null && from.getMemoryWithoutUpdate().get(mult) instanceof Number value)
            p.getMemoryWithoutUpdate().set(mult,value);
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

    // Scripted fleets can enter combat before the campaign clamps CR to 0..1.
    static float copiedCR(FleetMemberAPI from) {
        float cr=from.getRepairTracker().getBaseCR();
        return cr>0f ? Math.min(cr,1f) : 0f;
    }

    static FleetMemberAPI copyShip(FleetMemberAPI from,int side,boolean forRefit) {
        var fit=from.getVariant().clone();
        if (forRefit) refittable(fit);
        var ship=Global.getFactory().createFleetMember(from.getType(),fit);
        ship.setOwner(side);
        ship.setShipName(from.getShipName());
        ship.setSpriteOverride(from.getSpriteOverride());
        ship.setPersonalityOverride(from.getPersonalityOverride());
        ship.getRepairTracker().setMothballed(from.isMothballed());
        ShipCondition.copy(from,ship);
        return ship;
    }

    private static void refittable(ShipVariantAPI fit) {
        fit.setSource(VariantSource.REFIT);
        fit.setOriginalVariant(null);
        if (fit.getStationModules()==null) return;
        for (String slot:fit.getModuleSlots()) {
            var module=fit.getModuleVariant(slot);
            if (module==null) continue;
            // clone() took care of custom fits. Stock modules still point at the game's copy.
            if (module.isStockVariant()) {
                var copy=module.clone();
                refittable(copy);
                fit.setModuleVariant(slot,copy);
            } else refittable(module);
        }
    }

    // Give the copies the player's coordinates without putting another fleet on the campaign map.
    private static CampaignFleetAPI emptyLike(CampaignFleetAPI source) {
        var fleet=Global.getFactory().createEmptyFleet(source.getFaction().getId(),source.getName(),true);
        fleet.setName(source.getName());
        var anchor=Global.getSector().getPlayerFleet();
        fleet.setContainingLocation(anchor.getContainingLocation());
        fleet.setLocation(anchor.getLocation().x,anchor.getLocation().y);
        source.getTags().forEach(fleet::addTag);
        return fleet;
    }

    static CampaignFleetAPI side(List<CampaignFleetAPI> templates,Map<String,Integer> groups,int side) {
        groups.clear();
        if (templates.size()==1) return copy(templates.get(0),side);
        var combined=emptyLike(templates.get(0));
        var data=combined.getFleetData();
        data.setOnlySyncMemberLists(true);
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
                // The second Ordo still gets its own admiral's skills.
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
        if(data.getMembersListCopy().size()!=groups.size()) throw new IllegalStateException("Incomplete combined roster");
        return combined;
    }

    static CampaignFleetAPI copy(CampaignFleetAPI source, int side) {
        var fleet=emptyLike(source);
        fleet.setFacing(source.getFacing());
        if (source.isStationMode()) fleet.setStationMode(true);
        if (side==1) {
            var mem=source.getMemoryWithoutUpdate();
            for (String k: new ArrayList<>(mem.getKeys())) {
                Object val=mem.get(k);
                if (val instanceof Boolean || val instanceof Number || val instanceof String)
                    fleet.getMemoryWithoutUpdate().set(k,val);
            }
        }
        var members=source.getFleetData().getMembersListCopy();
        var flagship=source.getFlagship();
        boolean commandShuttle=side==0 && source==Global.getSector().getPlayerFleet()
                && flagship!=null && PlayerFleetSwap.shuttle(flagship);
        if (side==0) members.removeIf(PlayerFleetSwap::shuttle);
        if (members.isEmpty()) throw new IllegalArgumentException("This fleet is empty");
        Map<PersonAPI,PersonAPI> people=new IdentityHashMap<>();
        // Leave uncommanded Threat and Dweller fleets alone.
        var commander=source.getCommander();
        if (commander!=null && !commander.isDefault())
            fleet.setCommander(people.computeIfAbsent(commander,Fleets::person));
        FleetDataAPI data=fleet.getFleetData();
        data.setForceNoSync(true);
        Map<FleetMemberAPI,FleetMemberAPI> copies=new IdentityHashMap<>(members.size());
        try {
            if (source.hasTag(Adversary.APPLIED)) {
                // Adversary can leave replaced captains in the officer pool. Trust the ships.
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
                var ship=copyShip(m,side,false);
                data.addFleetMember(ship);
                copies.put(m,ship);
            }
            for (var m:members) {
                var ship=copies.get(m);
                ship.setFlagship(m==flagship || (commandShuttle && PlayerFleetSwap.wasLead(m)),false);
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
            ship.getRepairTracker().setCR(copiedCR(m));
            if (ship.getVariant()==m.getVariant() || (m.getCaptain()!=null && !m.getCaptain().isDefault()
                    && ship.getCaptain()!=people.get(m.getCaptain())))
                throw new IllegalStateException("Could not preserve loadout or captain for "+m.getShipName());
        }
        return fleet;
    }
}
