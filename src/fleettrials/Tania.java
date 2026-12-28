package fleettrials;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.combat.BattleCreationContext;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.campaign.StarSystem;
import java.util.List;
import java.util.function.Consumer;

// I Spectros I's fleet builders supply the ships and officers. Never run the quest commands.
enum Tania {
    RAMIREZ("ramirez","The Blood Trail of Ramirez","Ramirez Gonzaga / Extended deployment burn."),
    SPIES("spies","The Frost Fire","Hegemony spies / Junkyard ambush. All enemies deploy without objectives."),
    SENTINEL("sentinel","Carina Sentinel","Navarchy patrol / NTS Herald of Hope."),
    MONTRESSOR("montressor","The Montressor Fleet","Jim Hawkins / RLS Legacy."),
    SCAVENGER("scavenger","The Black Smith","Dark Scavenger / Asteroid field."),
    CHURCH("church","Holy Armada","Luddic Church revenge fleet / Ambush reinforcements."),
    REDEMPTION("redemption","Redemption","Final duel / Joseph Baumgart. No objectives. Uses the scavenger asteroid field to avoid triggering a campaign defeat.");

    static final String MOD="navarchy_of_tania";
    private static final String DUEL_FIELD="tania_asteroid_spawner";
    private static final String LOSS="tania_final_boss_fail_trigger";
    private static final String SAFE_FIELD="tania_asteroid_spawner2";
    final Opponents.Preset preset;
    private boolean unavailable;

    Tania(String key,String label,String description) {
        preset=new Opponents.Preset("tania/"+key,Opponents.Category.TANIA,label,description,1,0,null,null);
    }

    static Tania encounter(String id) {
        for (var entry:values()) if (entry.preset.id().equals(id)) return entry;
        throw new IllegalArgumentException(id);
    }

    static boolean enabled() {
        return Global.getSettings().getModManager().isModEnabled(MOD);
    }

    // Link one method at a time. An update can move a builder without breaking the other entries.
    boolean available() {
        if (unavailable || !enabled()) return false;
        try {
            Factories.get(this);
            return true;
        } catch (RuntimeException | LinkageError | AssertionError error) {
            disable(error);
            return false;
        }
    }

    private IllegalStateException disable(Throwable error) {
        unavailable=true;
        String message=preset.label()+" is unavailable until restart. Check starsector.log for "+preset.id()+".";
        Global.getLogger(Tania.class).warn(message,error);
        return new IllegalStateException(message,error);
    }

    CampaignFleetAPI snapshot() {
        if (!available()) throw new IllegalStateException(preset.label()+" is unavailable.");
        try {
            // The builders add a fleet to their anchor's location. This system never joins the sector.
            var system=new StarSystem("The Trials");
            Factories.get(this).accept(system.createToken(0,0));
            return extract(system.getFleets());
        } catch (RuntimeException | LinkageError | AssertionError error) {
            throw disable(error);
        }
    }

    CampaignFleetAPI extract(List<CampaignFleetAPI> fleets) {
        if (fleets.size()!=1) throw new IllegalStateException("Expected one fleet, got "+fleets.size());
        var source=fleets.get(0);
        if (source.getFlagship()==null || source.getCommander()==null || source.getCommander().isDefault())
            throw new IllegalStateException("Missing flagship or commander");
        for (var member:source.getFleetData().getMembersListCopy()) {
            var captain=member.getCaptain();
            if (captain!=null && captain.isDefault() && member.getPersonalityOverride()==null)
                member.setPersonalityOverride(captain.getPersonalityAPI().getId());
        }
        var copy=Fleets.copy(source,1);
        for (var ship:copy.getFleetData().getMembersListCopy()) {
            stripQuestTriggers(ship.getVariant());
        }
        return copy;
    }

    // The duel field also marks the real campaign as lost when a player ship dies.
    // Strip both triggers from the clone before it can reach either side or a refit.
    static void stripQuestTriggers(ShipVariantAPI variant) {
        for (String id:List.of(DUEL_FIELD,LOSS)) {
            if (!variant.hasHullMod(id)) continue;
            variant.removeMod(id);
            variant.removePermaMod(id);
            if (variant.hasHullMod(id)) throw new IllegalStateException("Cannot remove "+id);
        }
        if (variant.getStationModules()!=null) for (String slot:variant.getModuleSlots()) {
            var module=variant.getModuleVariant(slot);
            if (module!=null) stripQuestTriggers(module);
        }
    }

    boolean allowsObjectives() { return this!=SPIES && this!=REDEMPTION; }

    void configure(BattleCreationContext c) {
        c.aiRetreatAllowed=false;
        c.fightToTheLast=true;
        if (!allowsObjectives()) c.objectivesAllowed=false;
        if (this==SPIES) c.enemyDeployAll=true;
        if (this==RAMIREZ) {
            c.setInitialDeploymentBurnDuration(5*c.getInitialDeploymentBurnDuration());
            c.setNormalDeploymentBurnDuration(5*c.getNormalDeploymentBurnDuration());
        }
        if (this==REDEMPTION) {
            try {
                if (Global.getSettings().getHullModSpec(SAFE_FIELD)==null)
                    throw new IllegalStateException("Missing asteroid field "+SAFE_FIELD);
                c.getOtherFleet().getFlagship().getVariant().addMod(SAFE_FIELD);
            } catch (RuntimeException | LinkageError | AssertionError error) {
                throw disable(error);
            }
        }
    }

    private static final class Factories {
        static Consumer<SectorEntityToken> get(Tania entry) {
            return switch (entry) {
                case RAMIREZ -> data.scripts.world.campaign.tania_mission_unlocker_per_rep::addFleetRamirez;
                case SPIES -> data.scripts.world.campaign.tania_mission_unlocker_per_rep::addSpyFleet;
                case SENTINEL -> data.scripts.world.campaign.tania_mission_unlocker_per_rep::addSentinelFleet;
                case MONTRESSOR -> data.scripts.world.campaign.tania_mission_unlocker_per_rep::addMontressorFleet;
                case SCAVENGER -> data.scripts.world.campaign.tania_mission_unlocker_per_rep::addcreateDarkScavengerFleet;
                case CHURCH -> data.scripts.headache_rulescmd.tania_Spawn_Luddic_Fleet::addLuddicRevengeFleet;
                case REDEMPTION -> data.scripts.headache_rulescmd.tania_Spawn_Final_Boss::addFinalBossFleet;
            };
        }
    }
}
