package fleettrials.dcr;

import data.scripts.combatanalytics.damagedetection.DamageRecord;
import data.scripts.combatanalytics.damagedetection.DamageSummary;
import patchlib.api.context.AfterContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.After;
import patchlib.api.patch.Patch;

@Patch(target = @ClassMatch(type = DamageSummary.Builder.class))
public final class EmpRecordPatch {
    @After(target = @MethodMatch(methodName = "add", parameterTypes = {DamageRecord.class}))
    public static void record(AfterContext ctx) {
        if (ctx.getArg(0) instanceof DamageRecord hit && hit.empDamage > 0) EmpTracker.record(hit);
    }
}
