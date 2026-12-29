package data.scripts.combatanalytics;

import data.scripts.combatanalytics.data.CombatResult;
import java.util.List;

/** Black Box only. Reuse DCR's formatter if the normal single-file export is too large. */
public final class BlackBoxTsv {
    public static String format(CombatResult combat) {
        return CombatDataExporter.toTsv(List.of(combat));
    }
}
