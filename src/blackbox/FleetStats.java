package blackbox;

import blackbox.Reports.Stats;
import blackbox.dcr.MissileStats;
import data.scripts.combatanalytics.data.Ship;
import data.scripts.combatanalytics.data.ShipStatus;
import java.util.HashMap;
import java.util.Map;

import static blackbox.Reports.values;

// One side of a fight or batch. Add the underlying counts before computing rates.
final class FleetStats extends Stats {
    int fieldedDP,lostDP,zeroDP,zeroDPLost;
    double dpSeconds,dpDamage;
    final MissileStats missiles=new MissileStats();
    double pierce,trackedEMP,unknownEMP;
    int weapons,engines,mixedWeapons,mixedEngines,piercingHits;
    int piercingWeapons,piercingEngines,piercingMixedWeapons,piercingMixedEngines;
    record Disables(int pure,int mixed) {
        Disables add(Disables d) { return new Disables(pure+d.pure,mixed+d.mixed); }
    }
    final Map<String,Disables> empByWeapon=new HashMap<>();

    void field(Ship ship,double time,Stats hits) {
        if (ship.status==ShipStatus.NOT_FIELDED) return;
        ship(ship.status,time);
        boolean lost=ship.status==ShipStatus.DISABLED || ship.status==ShipStatus.DESTROYED;
        int dp=ship.deploymentPoints;
        if (dp<=0) {
            zeroDP++;
            if (lost) zeroDPLost++;
            return;
        }
        fieldedDP+=dp;
        if (lost) lostDP+=dp;
        if (time>0) {
            dpSeconds+=dp*time;
            if (hits!=null) dpDamage+=hits.shipDamage();
        }
    }

    void empRow(String[] c) {
        double amount=Double.parseDouble(c[12]);
        int w=Integer.parseInt(c[13]),e=Integer.parseInt(c[14]);
        int mw=Integer.parseInt(c[15]),me=Integer.parseInt(c[16]);
        empByWeapon.merge(c[4],new Disables(w+e,mw+me),Disables::add);
        trackedEMP+=amount;
        weapons+=w;
        engines+=e;
        mixedWeapons+=mw;
        mixedEngines+=me;
        if (c[10].equals("Unknown")) unknownEMP+=amount;
        if (c[10].equals("Through shield")) {
            pierce+=amount;
            piercingHits+=Integer.parseInt(c[11]);
            piercingWeapons+=w;
            piercingEngines+=e;
            piercingMixedWeapons+=mw;
            piercingMixedEngines+=me;
        }
    }

    void addFight(FleetStats s) {
        add(s);
        s.empByWeapon.forEach((key,value)->empByWeapon.merge(key,value,Disables::add));
        fieldedDP+=s.fieldedDP; lostDP+=s.lostDP; zeroDP+=s.zeroDP; zeroDPLost+=s.zeroDPLost;
        dpSeconds+=s.dpSeconds; dpDamage+=s.dpDamage;
        missiles.addFight(s.missiles);
        pierce+=s.pierce; trackedEMP+=s.trackedEMP; unknownEMP+=s.unknownEMP;
        weapons+=s.weapons; engines+=s.engines; mixedWeapons+=s.mixedWeapons; mixedEngines+=s.mixedEngines;
        piercingHits+=s.piercingHits; piercingWeapons+=s.piercingWeapons; piercingEngines+=s.piercingEngines;
        piercingMixedWeapons+=s.piercingMixedWeapons; piercingMixedEngines+=s.piercingMixedEngines;
    }

    double dpLossPercent() { return fieldedDP>0?100d*lostDP/fieldedDP:Double.NaN; }
    double damagePerDPMinute() { return dpSeconds>0?60*dpDamage/dpSeconds:Double.NaN; }
    double throughPercent() { return trackedEMP>0?100*pierce/trackedEMP:Double.NaN; }
    double unknownPercent() { return trackedEMP>0?100*unknownEMP/trackedEMP:Double.NaN; }

    String columns() {
        return damageColumns()+"\t"+values(deployed, deployed>0?hull*60/deployed:Double.NaN,
                disabled,destroyed,retreated,missiles.directFights>0?missiles.direct:"",missiles.meanAirborne(),pierce,weapons,engines);
    }

    static final String EXTRA=FIGHTERS+"\tDP fielded\tDP lost\tDP lost %\tZero DP fielded\tZero DP lost"
            +"\tDP seconds\tShip damage used for DP-minute rate\tShip damage per deployed DP-minute"
            +"\tBattle seconds in fights with launchers\tMicros per battle minute\tPeak airborne\tThrush splits"
            +"\tBattle seconds for saturation"
            +"\tTracked ship EMP\tConfirmed EMP through shields %\tUnknown EMP contact %\tThrough-shield EMP hits"
            +"\tMixed weapon disables\tMixed engine disables"
            +"\tThrough-shield EMP-only weapon disables\tThrough-shield EMP-only engine disables"
            +"\tThrough-shield mixed weapon disables\tThrough-shield mixed engine disables";

    String extraColumns() {
        return fighterColumns()+"\t"+values(fieldedDP,lostDP,dpLossPercent(),zeroDP,zeroDPLost,
                dpSeconds,dpDamage,damagePerDPMinute(),missiles.directFights>0?missiles.directSeconds:"",
                missiles.launchesPerMinute(),missiles.coveredFights>0?missiles.peak:"",
                missiles.thrushFights>0?missiles.splits:"",missiles.coveredFights>0?missiles.coveredSeconds:"",
                trackedEMP,throughPercent(),unknownPercent(),piercingHits,mixedWeapons,mixedEngines,
                piercingWeapons,piercingEngines,piercingMixedWeapons,piercingMixedEngines);
    }
}
