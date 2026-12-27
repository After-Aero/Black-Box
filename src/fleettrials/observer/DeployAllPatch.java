package fleettrials.observer;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.BattleCreationContext;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.mission.FleetSide;
import com.fs.starfarer.combat.CombatFleetManager;
import com.fs.starfarer.combat.ai.admiral.AdmiralAI;
import patchlib.api.context.Context;
import patchlib.api.context.FieldReadContext;
import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.FieldMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectFieldRead;
import patchlib.api.patch.RedirectMethodCall;
import patchlib.api.query.FieldQuery;
import patchlib.api.spec.FieldQuerySpec;

@Patch(target = @ClassMatch(
        packageName = "com.fs.starfarer.combat.ai.admiral",
        methodMatches = @MethodMatch(methodName = "objectiveChangedOwner", parameterCount = 2),
        fieldMatches = @FieldMatch(type = AdmiralAI.class)))
public final class DeployAllPatch {
    private static final FieldQuerySpec ADMIRAL = FieldQuery.create().type(AdmiralAI.class).build();

    private static boolean deployAll(Context context) {
        CombatEngineAPI engine = Global.getCombatEngine();
        if (engine == null) return false;
        Object admiral = engine.getCustomData().get(FleetObserver.DEPLOY_ALL_ADMIRAL);
        return admiral != null && context.getField(ADMIRAL).get() == admiral
                && engine.getFleetManager(FleetSide.PLAYER).getAdmiralAI() == admiral;
    }

    // RC10 checks enemyDeployAll && fleet.getOwner() == 1 in the reinforcement tick.
    // Override only these two reads. The ship picker, DP budget and actual owners stay vanilla.
    @RedirectFieldRead(target = @MethodMatch(parameterTypes = float.class),
            owner = @ClassMatch(type = BattleCreationContext.class),
            field = @FieldMatch(fieldName = "enemyDeployAll"))
    public static void checkDeploymentFlag(FieldReadContext context) {
        context.setResult((boolean) context.read() || deployAll(context));
    }

    @RedirectMethodCall(target = @MethodMatch(parameterTypes = float.class),
            owner = @ClassMatch(type = CombatFleetManager.class),
            call = @MethodMatch(methodName = "getOwner", parameterCount = 0))
    public static void checkDeploymentSide(MethodCallContext context) {
        int owner = (int) context.call();
        context.setResult(owner == 0 && deployAll(context) ? 1 : owner);
    }
}
