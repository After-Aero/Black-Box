package fleettrials;

import com.fs.starfarer.api.impl.combat.BattleCreationPluginImpl;
import com.fs.starfarer.api.mission.MissionDefinitionAPI;
import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectMethodCall;

@Patch(target=@ClassMatch(type=BattleCreationPluginImpl.class))
public final class ObjectivePatch {
    // RC10 mixes the enemy ship count into the map seed. Place the points after terrain rolls.
    @RedirectMethodCall(target=@MethodMatch(methodName="initBattle",parameterCount=2),
            owner=@ClassMatch(type=BattleCreationPluginImpl.class),
            call=@MethodMatch(methodName="addObjectives",parameterCount=3))
    public static void place(MethodCallContext call) {
        var batch=Trials.batch;
        if (batch==null || batch.context!=call.getArg(0) || batch.objectives==ObjectiveLayout.RANDOM) {
            call.call();
            return;
        }
        batch.objectives.place((MissionDefinitionAPI)call.getCallArg(0));
    }
}
