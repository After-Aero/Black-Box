package blackbox;

import com.fs.starfarer.api.*;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.listeners.CampaignInputListener;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.combat.MissileAIPlugin;
import com.fs.starfarer.api.combat.MissileAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import blackbox.dcr.Micromissiles;
import blackbox.dcr.BlackBoxIntel;
import blackbox.observer.FleetObserver;
import java.util.List;
import org.lwjgl.input.Keyboard;

public final class BlackBox extends BaseModPlugin {
    static final String FOLDER="Black Box";
    static Batch batch;

    @Override public PluginPick<MissileAIPlugin> pickMissileAI(MissileAPI missile, ShipAPI ship) {
        Micromissiles.launch(missile, ship);
        return null;
    }

    @Override public void onGameLoad(boolean newGame) {
        BlackBoxIntel.reset();
        Bounties.reset();
        BlackBoxSettings.restore();
        batch = null;
        FleetObserver.register();
        var listeners = Global.getSector().getListenerManager();
        if (!listeners.hasListenerOfClass(Hotkey.class)) listeners.addListener(new Hotkey(), true);
    }

    @Override public void beforeGameSave() { BlackBoxIntel.beforeSave(); }
    @Override public void afterGameSave() { BlackBoxIntel.afterSave(); }
    @Override public void onGameSaveFailed() { BlackBoxIntel.afterSave(); }

    static boolean shortcut(InputEventAPI e) {
        return !e.isConsumed() && e.isKeyDownEvent() && e.isShiftDown() && !e.isCtrlDown()
                && !e.isAltDown() && !e.isRepeat() && e.getEventValue() == Keyboard.KEY_F9;
    }

    public static final class Hotkey implements CampaignInputListener {
        public int getListenerInputPriority() { return 110; }
        public void processCampaignInputPreFleetControl(List<InputEventAPI> events) {}
        public void processCampaignInputPostCore(List<InputEventAPI> events) {}
        public void processCampaignInputPreCore(List<InputEventAPI> events) {
            for (var event : events) {
                if (!shortcut(event)) continue;
                SectorAPI sector = Global.getSector();
                CampaignUIAPI ui = sector.getCampaignUI();
                if (ui.isShowingDialog() || ui.isShowingMenu() || ui.getCurrentCoreTab()!=null
                        || sector.getPlayerFleet()==null || sector.getPlayerFleet().getBattle()!=null) return;
                event.consume();
                batch = null;
                ui.showInteractionDialog(new BlackBoxDialog(), null);
                return;
            }
        }
    }
}
