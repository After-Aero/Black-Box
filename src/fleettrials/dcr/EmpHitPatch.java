package fleettrials.dcr;

import data.scripts.combatanalytics.damagedetection.DamageCollector;
import patchlib.api.context.AfterContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.After;
import patchlib.api.patch.Patch;

// Follow DCR's own hit stack. A hit can cause another hit before it finishes.
@Patch(target = @ClassMatch(type = DamageCollector.class))
public final class EmpHitPatch {
    @After(target = @MethodMatch(methodName = "beginHit", parameterCount = 3))
    public static void begin(AfterContext ctx) {
        EmpTracker.enter(ctx.getArg(0), ctx.getArg(1));
    }

    @After(target = @MethodMatch(methodName = "skipHit", parameterCount = 0))
    public static void skip(AfterContext ctx) {
        EmpTracker.enter(null, null);
    }

    @After(target = @MethodMatch(methodName = "endHit", parameterCount = 2))
    public static void end(AfterContext ctx) {
        EmpTracker.leave();
    }

    @After(target = @MethodMatch(methodName = "abortHit", parameterCount = 0))
    public static void abort(AfterContext ctx) {
        EmpTracker.leave();
    }
}
