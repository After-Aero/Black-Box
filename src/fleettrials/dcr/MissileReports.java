package fleettrials.dcr;

import java.util.*;

/** Store plain rows outside the campaign save, keyed by DCR's own combat ID. */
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

    static Summary summary(Set<String> ids) {
        if (ids == null || ids.isEmpty()) return null;
        Totals player = new Totals(0,0,0), enemy = player;
        double duration = 0;
        try {
            for (String id : ids) {
                double battle = 0;
                for (String row : ROWS.load(id).split("\\R")) {
                    String[] cells = row.split("\t",-1);
                    if (cells.length != 16 || !cells[2].equals("Fleet")) continue;
                    if (cells[1].equals("Player")) player = player.add(cells);
                    if (cells[1].equals("Enemy")) enemy = enemy.add(cells);
                    battle = Double.parseDouble(cells[12]);
                }
                // Do not display a partial average for a mixed selection of new and historical battles.
                if (battle <= 0) return null;
                duration += battle;
            }
        } catch (NumberFormatException invalid) {
            return null;
        }
        return new Summary(player, enemy, duration);
    }
}
