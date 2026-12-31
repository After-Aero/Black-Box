package blackbox.observer;

import blackbox.BlackBox;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SectorAPI;
import com.fs.starfarer.api.combat.BattleCreationContext;
import com.fs.starfarer.api.combat.CombatEngineAPI;

public final class FleetObserver {
    private FleetObserver() {}

    public static final String ACTIVE_ADMIRAL = "aero_black_box.activeAdmiral";
    public static final String DEPLOY_ALL_ADMIRAL = "aero_black_box.deployAllAdmiral";

    // Keep the choice in the campaign save. Simulations read the battle context.
    private static final String KEY = "ai_fleet_observer.enabled";

    public static boolean enabled(SectorAPI sector) {
        return sector != null && Boolean.TRUE.equals(sector.getPersistentData().get(KEY));
    }

    public static boolean shouldObserve(CombatEngineAPI engine) {
        if (!engine.isInCampaign() || engine.isSimulation() || engine.isMission()) return false;
        if (engine.getContext() instanceof ObservedBattle battle) return !battle.manual;
        return enabled(Global.getSector());
    }

    public static boolean deployAllFor(BattleCreationContext battle) {
        if (battle instanceof ObservedBattle observed) return observed.playerDeployAll;
        return BlackBox.lunaOption("afo_deployAll");
    }

    public static void toggle(SectorAPI sector) {
        boolean next = !enabled(sector);
        sector.getPersistentData().put(KEY, next);
        sector.getCampaignUI().addMessage(next ? "Admiral AI ON - automatic deployment and combat."
                                               : "Admiral AI OFF - normal player controls.");
    }
}
