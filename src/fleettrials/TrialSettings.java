package fleettrials;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.SettingsAPI;
import java.util.List;

/** Temporary RC10 runtime settings. The files on disk and the save are never edited. */
final class TrialSettings {
    static final List<Integer> SPEEDS=List.of(1,2,4,6,8,10,12,15,20,30);
    private static final String IDLE="idleWhileWindowNotVisible";
    private static final String STEPS="combatStepsPerFrame";
    private static final String MULT="combatSpeedMult";
    private static TrialSettings active;
    private final SettingsAPI settings;
    private final boolean idle;
    private final float steps, mult;

    private TrialSettings(SettingsAPI settings) {
        this.settings=settings;
        idle=settings.getBoolean(IDLE);
        steps=settings.getFloat(STEPS);
        mult=settings.getFloat(MULT);
    }

    static void begin(int speed) {
        if (!SPEEDS.contains(speed)) throw new IllegalArgumentException("Invalid simulation speed");
        restore();
        var s=Global.getSettings();
        active=new TrialSettings(s);
        try {
            // Campaign dialogs pause the sector. RC10 normally blocks their updates when unfocused.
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
                if (isDone() || Trials.batch!=null) return;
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
