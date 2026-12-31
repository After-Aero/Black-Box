package blackbox.dcr;

import com.fs.starfarer.api.combat.CombatEngineAPI;
import data.scripts.combatanalytics.damagedetection.DamageDetector;
import data.scripts.combatanalytics.damagedetection.DamageDetectorResult;
import patchlib.api.context.AfterContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.After;
import patchlib.api.patch.Patch;

@Patch(target = @ClassMatch(type = DamageDetector.class))
public final class DetectionPatch {
    @After(target = @MethodMatch(methodName = "init", parameterTypes = {CombatEngineAPI.class}))
    public static void startMicros(AfterContext context) {
        CombatDetails.reset();
        CombatEngineAPI engine = (CombatEngineAPI) context.getArg(0);
        Micromissiles.begin(engine);
        EmpTracker.begin(engine);
    }

    @After(target = @MethodMatch(methodName = "advance", parameterTypes = {float.class}))
    public static void countMicros(AfterContext context) {
        Micromissiles.advance();
        EmpTracker.advance();
    }

    @After(target = @MethodMatch(methodName = "complete", parameterCount = 0))
    public static void finishMicros(AfterContext context) {
        DamageDetectorResult result = context.getInferredReturnValue();
        String missiles = Micromissiles.finish(result);
        String emp = EmpTracker.finish(result);
        if (result != null) CombatDetails.capture(result.combatId, missiles, emp);
    }
}
