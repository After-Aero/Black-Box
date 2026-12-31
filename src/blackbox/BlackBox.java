package blackbox;

import com.fs.starfarer.api.*;
import com.fs.starfarer.api.combat.MissileAIPlugin;
import com.fs.starfarer.api.combat.MissileAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import blackbox.dcr.CampaignReports;
import blackbox.dcr.Micromissiles;
import lunalib.lunaSettings.LunaSettings;

public final class BlackBox extends BaseModPlugin {
    static final String FOLDER="Black Box";
    static final String SHORTCUT="Ctrl + B";
    static final String ADMIRAL_SHORTCUT="Ctrl + A";
    static Batch batch;

    public static boolean lunaOption(String field) {
        return Global.getSettings().getModManager().isModEnabled("lunalib")
                && Boolean.TRUE.equals(LunaSettings.getBoolean("aero_black_box",field));
    }

    @Override public PluginPick<MissileAIPlugin> pickMissileAI(MissileAPI missile, ShipAPI ship) {
        Micromissiles.launch(missile, ship);
        return null;
    }

    @Override public void onGameLoad(boolean newGame) {
        CampaignReports.onLoad();
        SessionIntel.onLoad();
        Bounties.reset();
        BlackBoxSettings.restore();
        batch = null;
        try {
            ExportFiles.prepareImports();
        } catch (java.io.IOException | RuntimeException error) {
            Global.getLogger(BlackBox.class).warn("Could not create Imported Fleets",error);
        }
    }

    @Override public void beforeGameSave() {
        CampaignReports.prune();
        SessionIntel.beforeSave();
    }
    @Override public void afterGameSave() { SessionIntel.afterSave(); }
    @Override public void onGameSaveFailed() { SessionIntel.afterSave(); }
}
