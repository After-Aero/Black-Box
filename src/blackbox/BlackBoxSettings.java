package blackbox;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.SettingsAPI;
import java.util.List;

final class BlackBoxSettings {
    static final List<Integer> SPEEDS=List.of(1,2,4,6,8,10,12,15,20,30);
    private static final String IDLE="idleWhileWindowNotVisible";
    private static final String STEPS="combatStepsPerFrame";
    private static final String MULT="combatSpeedMult";
    private static BlackBoxSettings active;
    private final SettingsAPI settings;
    private final boolean idle;
    private final float steps, mult;

    private BlackBoxSettings(SettingsAPI settings) {
        this.settings=settings;
        idle=settings.getBoolean(IDLE);
        steps=settings.getFloat(STEPS);
        mult=settings.getFloat(MULT);
    }

    static void begin(int speed) {
        if (!SPEEDS.contains(speed)) throw new IllegalArgumentException("Invalid simulation speed");
        restore();
        var s=Global.getSettings();
        active=new BlackBoxSettings(s);
        try {
            // Otherwise a batch stalls between fights when Starsector loses focus.
            s.setBoolean(IDLE,false);
            s.setFloat(STEPS,(float)speed);
            s.setFloat(MULT,1f);
        } catch (RuntimeException | LinkageError e) {
            restore();
            throw e;
        }
    }

    // A mod can close a dialog directly without sending an option event.
    static void watch(InteractionDialogAPI dialog) {
        var owner=active;
        Global.getSector().addTransientScript(new EveryFrameScript() {
            public boolean isDone() { return active!=owner; }
            public boolean runWhilePaused() { return true; }
            public void advance(float amount) {
                if (isDone() || BlackBox.batch!=null) return;
                var ui=Global.getSector().getCampaignUI();
                var current=ui.getCurrentInteractionDialog();
                if (!ui.isShowingDialog() || (current!=null && current!=dialog && current.getPlugin()!=dialog.getPlugin()))
                    restore();
            }
        });
    }

    static void restore() {
        var before=active;
        if (before==null) return;
        active=null;
        try {
            before.settings.setFloat(STEPS,before.steps);
        } finally {
            try { before.settings.setFloat(MULT,before.mult); }
            finally { before.settings.setBoolean(IDLE,before.idle); }
        }
    }
}
