package fleettrials.observer;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignUIAPI;
import com.fs.starfarer.api.campaign.SectorAPI;
import com.fs.starfarer.api.campaign.listeners.CampaignInputListener;
import com.fs.starfarer.api.combat.BattleCreationContext;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.input.InputEventAPI;
import java.util.List;
import org.lwjgl.input.Keyboard;
import lunalib.lunaSettings.LunaSettings;

public final class FleetObserver {
    private FleetObserver() {}

    public static final String ACTIVE_ADMIRAL = "aero_fleet_trials.activeAdmiral";
    public static final String DEPLOY_ALL_ADMIRAL = "aero_fleet_trials.deployAllAdmiral";

    // Keep the campaign's Shift+F8 choice. Trials only read the battle context.
    private static final String KEY = "ai_fleet_observer.enabled";

    public static boolean enabled(SectorAPI sector) {
        return sector != null && Boolean.TRUE.equals(sector.getPersistentData().get(KEY));
    }

    public static boolean shouldObserve(CombatEngineAPI engine) {
        if (!engine.isInCampaign() || engine.isSimulation() || engine.isMission()) return false;
        return engine.getContext() instanceof ObservedBattle || enabled(Global.getSector());
    }

    public static boolean deployAllFor(BattleCreationContext battle) {
        if (battle instanceof ObservedBattle observed) return observed.playerDeployAll;
        return Global.getSettings().getModManager().isModEnabled("lunalib")
                && Boolean.TRUE.equals(LunaSettings.getBoolean("aero_fleet_trials", "afo_deployAll"));
    }

    public static void register() {
        var listeners = Global.getSector().getListenerManager();
        if (!listeners.hasListenerOfClass(Toggle.class)) {
            listeners.addListener(new Toggle(), true);
        }
    }

    public static final class Toggle implements CampaignInputListener {
        public int getListenerInputPriority() { return 100; }
        public void processCampaignInputPreFleetControl(List<InputEventAPI> events) {}
        public void processCampaignInputPostCore(List<InputEventAPI> events) {}

        public void processCampaignInputPreCore(List<InputEventAPI> events) {
            for (InputEventAPI event : events) {
                if (event.isConsumed() || !event.isKeyDownEvent() ||
                        event.getEventValue() != Keyboard.KEY_F8 || !event.isShiftDown() ||
                        event.isCtrlDown() || event.isAltDown()) continue;
                SectorAPI sector = Global.getSector();
                CampaignUIAPI ui = sector.getCampaignUI();
                if (ui.isShowingDialog() || ui.isShowingMenu() || ui.getCurrentCoreTab() != null ||
                        sector.getPlayerFleet() == null || sector.getPlayerFleet().getBattle() != null) return;
                // Starsector rejects event data access after consume().
                boolean repeat = event.isRepeat();
                event.consume();
                if (repeat) continue;
                boolean next = !enabled(sector);
                sector.getPersistentData().put(KEY, next);
                ui.addMessage(next ? "Admiral AI ON - automatic deployment and combat."
                                   : "Admiral AI OFF - normal player controls.");
            }
        }
    }
}
