package fleettrials.dcr;

import patchlib.api.context.AfterContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.After;
import patchlib.api.patch.Patch;

// RC10's short overload forwards to this one. Keep the impact point's shield state
// now, since the shield can drop or turn before the arc applies its damage.
@Patch(target = @ClassMatch(typeName = "com.fs.starfarer.combat.CombatEngine"))
public final class EmpArcPatch {
    @After(target = @MethodMatch(methodName = "spawnEmpArcPierceShields", parameterCount = 13))
    public static void spawned(AfterContext ctx) {
        EmpTracker.spawned(ctx.getReturnValue(), ctx.getArg(1), ctx.getArg(2), ctx.getArg(3));
    }
}
