package data.scripts.combatanalytics;

import data.scripts.combatanalytics.data.CombatResult;
import java.util.List;

/** Fleet Trials only. Reuse DCR's formatter if the normal single-file export is too large. */
public final class TrialTsv {
    public static String format(CombatResult combat) {
        return CombatDataExporter.toTsv(List.of(combat));
    }
}
