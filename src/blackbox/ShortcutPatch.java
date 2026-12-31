package blackbox;

import blackbox.observer.FleetObserver;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BattleCreationPlugin;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.mission.MissionDefinitionAPI;
import com.fs.starfarer.campaign.CampaignState;
import java.util.List;
import org.lwjgl.input.Keyboard;
import patchlib.api.context.BeforeContext;
import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.Before;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectMethodCall;

@Patch(target=@ClassMatch(type=CampaignState.class))
public final class ShortcutPatch {
    // RC10 copies the input list for campaign listeners before filtering consumed events.
    @Before(target=@MethodMatch(methodName="processInput",parameterCount=2),order=Integer.MIN_VALUE)
    public static void beforeListeners(BeforeContext context) {
        campaignInput((List<?>)context.getArg(0));
    }

    private static int ctrlKey(InputEventAPI event) {
        if (event.isConsumed() || !event.isKeyDownEvent() || !event.isCtrlDown()
                || event.isShiftDown() || event.isAltDown() || event.isRepeat()) return Keyboard.KEY_NONE;
        return event.getEventValue();
    }

    static void campaignInput(List<?> events) {
        SessionIntel.showPendingNotice();
        for (int i=0;i<events.size();i++) {
            if (!(events.get(i) instanceof InputEventAPI event)) continue;
            int key=ctrlKey(event);
            if (key!=Keyboard.KEY_A && key!=Keyboard.KEY_B) continue;
            var sector=Global.getSector();
            var ui=sector.getCampaignUI();
            if (ui.isShowingDialog() || ui.isShowingMenu() || ui.getCurrentCoreTab()!=null
                    || Global.getSettings().isShowingCodex() || sector.getPlayerFleet()==null
                    || sector.getPlayerFleet().getBattle()!=null) return;
            event.consume();
            events.remove(i--);
            if (key==Keyboard.KEY_A) {
                FleetObserver.toggle(sector);
                continue;
            }
            BlackBox.batch=null;
            ui.showInteractionDialog(new BlackBoxDialog(),null);
            return;
        }
    }

    // Mission plugins run in insertion order, ahead of global combat plugins.
    // Only the shortcut goes first. The simulation clock keeps its normal place.
    @RedirectMethodCall(target=@MethodMatch(methodName="startBattle",parameterTypes=BattleCreationContext.class),
            owner=@ClassMatch(type=BattleCreationPlugin.class),
            call=@MethodMatch(methodName="initBattle",parameterCount=2),order=Integer.MIN_VALUE)
    public static void beforeBattleSetup(MethodCallContext call) {
        var batch=BlackBox.batch;
        if (batch!=null && batch.context!=null && batch.context==call.getCallArg(0)) {
            var mission=(MissionDefinitionAPI)call.getCallArg(1);
            mission.addPlugin(new StopKey());
        }
        call.call();
    }

    static final class StopKey extends BaseEveryFrameCombatPlugin {
        private CombatEngineAPI engine;
        @Override public void init(CombatEngineAPI engine) { this.engine=engine; }

        @Override public void processInputPreCoreControls(float amount,List<InputEventAPI> events) {
            var batch=BlackBox.batch;
            if (batch==null || batch.stopped!=null || batch.context==null || batch.context!=engine.getContext()) return;
            for (var event:events) if (ctrlKey(event)==Keyboard.KEY_B) {
                event.consume();
                batch.stop(engine,"Interrupted");
                return;
            }
        }
    }
}
