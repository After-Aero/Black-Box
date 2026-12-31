package blackbox.dcr;

import data.scripts.combatanalytics.BlackBoxResult;
import data.scripts.combatanalytics.CombatDataExporter;
import data.scripts.combatanalytics.data.CombatResult;
import java.io.IOException;
import java.util.List;
import patchlib.api.context.AfterContext;
import patchlib.api.context.BeforeContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.After;
import patchlib.api.patch.Before;
import patchlib.api.patch.Patch;

@Patch(target = @ClassMatch(type = CombatDataExporter.class))
public final class ExportPatch {
    @After(target = @MethodMatch(methodName = "toTsv", parameterTypes = {List.class}))
    public static void exportMicros(AfterContext context) {
        @SuppressWarnings("unchecked")
        List<CombatResult> results = (List<CombatResult>) context.getArg(0);
        String original = (String) context.getReturnValue();
        String expanded = appendDetails(original, results);
        if (expanded != original) context.setReturnValue(expanded);
    }

    static String appendDetails(String original, List<CombatResult> results) {
        var micros = new StringBuilder();
        var emp = new StringBuilder();
        for (var result : results) {
            var details = CombatDetails.of(result);
            micros.append(details.missiles());
            emp.append(details.emp());
        }
        boolean canSplit = results.size() == 1 && results.get(0) instanceof BlackBoxResult;
        String expanded = MissileReports.ROWS.append(original, micros, canSplit);
        return EmpTracker.ROWS.append(expanded, emp, canSplit);
    }

    @Before(target = @MethodMatch(methodName = "export", parameterTypes = {List.class}))
    public static void exportSimulation(BeforeContext context) throws IOException {
        var results = (List<?>) context.getArg(0);
        if (results.size() == 1 && results.get(0) instanceof BlackBoxResult fight)
            context.skipOriginal(fight.export().receipt());
    }
}
