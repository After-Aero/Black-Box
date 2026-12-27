package fleettrials.dcr;

import data.scripts.combatanalytics.CombatDataExporter;
import data.scripts.combatanalytics.data.CombatResult;
import java.util.List;
import patchlib.api.context.AfterContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.After;
import patchlib.api.patch.Patch;

@Patch(target = @ClassMatch(type = CombatDataExporter.class))
public final class ExportPatch {
    @After(target = @MethodMatch(methodName = "toTsv", parameterTypes = {List.class}))
    public static void exportMicros(AfterContext context) {
        @SuppressWarnings("unchecked")
        List<CombatResult> results = (List<CombatResult>) context.getArg(0);
        String original = (String) context.getReturnValue();
        String expanded = MissileReports.ROWS.append(original, results);
        expanded = EmpTracker.ROWS.append(expanded, results);
        if (expanded != original) context.setReturnValue(expanded);
    }
}
