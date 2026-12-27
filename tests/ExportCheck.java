package data.scripts.combatanalytics;
import data.scripts.combatanalytics.data.CombatResult;
import java.util.List;
public class ExportCheck {
    public static String tsv(List<CombatResult> results) {
        return CombatDataExporter.toTsv(results);
    }
}
