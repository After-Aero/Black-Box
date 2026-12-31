package blackbox.dcr;

import data.scripts.combatanalytics.IntelCombatReport;
import java.util.*;

final class MissileReports {
    private static final String HEADER = "Combat ID\tSide\tScope\tHull ID\tShip ID\tShip\tSource\tLaunches"
            + "\tPer battle minute\tMean airborne\tPeak airborne\tMissile seconds\tBattle seconds"
            + "\tShip seconds\tPer ship minute\tScan only\r\n";
    static final ReportRows ROWS = new ReportRows("DCR_Micros_", "Micromissile launches", HEADER);

    record Summary(MissileStats player, MissileStats enemy) {
        Summary() { this(new MissileStats(), new MissileStats()); }
        int lines() { return (player.coveredFights > 0 ? 1 : 0) + (enemy.coveredFights > 0 ? 1 : 0); }
    }

    static Summary summary(IntelCombatReport report) {
        Set<String> ids = report._combatResultIds;
        if (ids == null || ids.isEmpty()) return new Summary();
        if (report instanceof BlackBoxIntel entry) {
            if (entry.results().isEmpty()) return new Summary();
            return summarize(List.of(CombatDetails.of(entry.results().get(0))));
        }
        return summarize(() -> ids.stream().map(CampaignReports::load).iterator());
    }

    static Summary summarize(Iterable<CombatDetails> fights) {
        var total = new Summary();
        try {
            for (var fight : fights) {
                if (fight.missiles().isEmpty()) continue;
                var battle = new Summary();
                for (String row : fight.missiles().split("\\R")) {
                    String[] cells = row.split("\t", -1);
                    if (cells.length != 16) continue;
                    if (cells[1].equals("Player")) battle.player().readRow(cells);
                    else if (cells[1].equals("Enemy")) battle.enemy().readRow(cells);
                }
                total.player().addFight(battle.player());
                total.enemy().addFight(battle.enemy());
            }
        } catch (NumberFormatException invalid) {
            return new Summary();
        }
        return total;
    }
}
