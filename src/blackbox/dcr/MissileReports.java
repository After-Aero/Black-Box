package blackbox.dcr;

import data.scripts.combatanalytics.IntelCombatReport;
import java.util.*;

final class MissileReports {
    private static final String HEADER = "Combat ID\tSide\tScope\tHull ID\tShip ID\tShip\tSource\tLaunches"
            + "\tPer battle minute\tMean airborne\tPeak airborne\tMissile seconds\tBattle seconds"
            + "\tShip seconds\tPer ship minute\tScan only\r\n";
    static final ReportRows ROWS = new ReportRows("DCR_Micros_", "Micromissile launches", HEADER);

    record Totals(int count, double seconds, int peak) {
        Totals add(String[] cells) {
            return new Totals(count + Integer.parseInt(cells[7]), seconds + Double.parseDouble(cells[11]),
                    Math.max(peak, Integer.parseInt(cells[10])));
        }
    }

    record Summary(Totals player, Totals enemy, double duration) {}

    static Summary summary(IntelCombatReport report) {
        Set<String> ids = report._combatResultIds;
        if (ids == null || ids.isEmpty()) return null;
        if (report instanceof BlackBoxIntel entry) {
            if (entry.results().isEmpty()) return null;
            return summarize(List.of(CombatDetails.of(entry.results().get(0))));
        }
        return summarize(() -> ids.stream().map(CampaignReports::load).iterator());
    }

    static Summary summarize(Iterable<CombatDetails> fights) {
        Totals player = new Totals(0,0,0), enemy = player;
        double duration = 0;
        try {
            for (var fight : fights) {
                double battle = 0;
                for (String row : fight.missiles().split("\\R")) {
                    String[] cells = row.split("\t",-1);
                    if (cells.length != 16 || !cells[2].equals("Fleet")) continue;
                    if (cells[1].equals("Player")) player = player.add(cells);
                    if (cells[1].equals("Enemy")) enemy = enemy.add(cells);
                    battle = Double.parseDouble(cells[12]);
                }
                // An older fight with no launch data would skew the average.
                if (battle <= 0) return null;
                duration += battle;
            }
        } catch (NumberFormatException invalid) {
            return null;
        }
        return duration > 0 ? new Summary(player, enemy, duration) : null;
    }
}
