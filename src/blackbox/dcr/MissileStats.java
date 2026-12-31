package blackbox.dcr;

// One side. A fight with both sources counts once towards saturation.
public final class MissileStats {
    public int direct, splits, peak, directFights, thrushFights, coveredFights;
    public double directSeconds, coveredSeconds, airtime;

    public void readRow(String[] cells) {
        String scope = cells[2], source = cells[6];
        if (scope.equals("Ship") && source.equals("Thrush splits")) {
            splits += Integer.parseInt(cells[7]);
            return;
        }
        boolean combined = scope.equals("Saturation") && source.equals("Direct + Thrush");
        if (!combined && !(scope.equals("Fleet") && source.equals("Direct launchers"))) return;
        double duration = Double.parseDouble(cells[12]);
        if (duration <= 0 || !Double.isFinite(duration)) return;
        // The joint sample supersedes the direct one, whichever row came first.
        if (combined) {
            thrushFights = 1;
            airtime = 0;
            peak = 0;
        } else {
            directFights = 1;
            directSeconds = duration;
            direct += Integer.parseInt(cells[7]);
            if (thrushFights > 0) return;
        }
        coveredFights = 1;
        coveredSeconds = duration;
        airtime += Double.parseDouble(cells[11]);
        peak = Math.max(peak, Integer.parseInt(cells[10]));
    }

    public void addFight(MissileStats fight) {
        direct += fight.direct;
        splits += fight.splits;
        peak = Math.max(peak, fight.peak);
        directFights += fight.directFights;
        thrushFights += fight.thrushFights;
        coveredFights += fight.coveredFights;
        directSeconds += fight.directSeconds;
        coveredSeconds += fight.coveredSeconds;
        airtime += fight.airtime;
    }

    public double launchesPerMinute() { return directSeconds > 0 ? 60d * direct / directSeconds : Double.NaN; }
    public double meanAirborne() { return coveredSeconds > 0 ? airtime / coveredSeconds : Double.NaN; }
}
