package blackbox;

import blackbox.BatchReport.Fight;
import blackbox.Reports.Stats;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import data.scripts.combatanalytics.data.*;
import java.util.*;

final class AggregateTests {
    private static Map<String,String> columns(String header,String row) {
        String[] names=header.split("\t",-1),values=row.split("\t",-1);
        assert names.length==values.length && !row.contains("NaN") && !row.contains("Infinity"):row;
        var result=new HashMap<String,String>();
        for (int i=0;i<names.length;i++) {
            String previous=result.put(names[i],values[i]);
            assert previous==null:names[i];
        }
        return result;
    }

    // Called with DCR patched, so the fighter target survives its weapon aggregation.
    static void fighterBreakdown(Batch batch) throws Exception {
        var source=ship(10,ShipStatus.OK);
        var fighter=new Ship("wing","Wing",HullSize.FIGHTER,"Fighter",5,0,1,0,"","wing",ShipStatus.OK,"",0);
        var hit=new Damage("pd","PD",11,21,31,0,false,source,fighter,1);
        var combat=new CombatResult("pd","Test","Target",10000L,new Damage[]{hit},10f,CombatGoal.BATTLE,List.of(source));
        var count=new WeaponCountingDamage(source,"PD",0,0);
        count.fighterKills=1;
        combat.weaponCountingDamages=new WeaponCountingDamage[]{count};
        batch.report.complete(batch,combat,true,"pd.tsv");
        batch.report.checkpoint(true);
        var report=batch.report.result();
        assert report.totals[0].fighterDamage()==63 && report.totals[0].fighterKills==1;
        assert report.ships.values().iterator().next().total.fighterDamage()==63;
        assert report.weapons.values().iterator().next().fighterDamage()==63;
        for (String name:List.of("batch","runs","ships","weapons")) {
            var rows=Tests.files.get(batch.report.output.path()+"Data/"+name+".tsv").lines().toList();
            var row=columns(rows.get(0),rows.get(1));
            assert row.get("Fighter shields").equals("11.0") && row.get("Fighter armor").equals("21.0"):row;
            assert row.get("Fighter hull").equals("31.0") && row.get("Fighter damage").equals("63.0"):row;
            assert row.get("Fighter kills").equals("1") && row.get("Ship kills").equals("0"):row;
        }
    }

    static void run(String[] summary,String runs) {
        var totals=columns(summary[0],summary[1]);
        assert totals.get("Battles").equals("2") && totals.get("Median fight seconds").equals("60.0");
        assert totals.get("Fights with launchers").equals("0");
        assert totals.get("Fights with Thrush").equals("0") && totals.get("Fights for saturation").equals("0");
        for (String key:List.of("Micros","Mean airborne","Micros per battle minute","Median peak airborne",
                "Peak airborne","Thrush splits","Confirmed EMP through shields %","Unknown EMP contact %"))
            assert totals.get(key).isEmpty():key;
        var rows=runs.lines().toList();
        assert rows.size()==6;
        var last=columns(rows.get(0),rows.get(5));
        assert last.get("Outcome").contains("Interrupted") && last.get("DP lost").isEmpty();
        missiles();
        emp();
        ships();
        System.out.println("Batch statistics passed. Mixed launcher coverage, EMP, fighters, DP, spread and interrupted fights.");
    }

    private static void missiles() {
        String direct="a\tPlayer\tFleet\tAll\t\t\tDirect launchers\t7\t0\t0\t5\t12.5\t10\t\t\t0\n";
        String split="a\tEnemy\tShip\tH\ts\tShip\tThrush splits\t4\t24\t0.8\t3\t8\t10\t\t\t0\n";
        String joint="a\tEnemy\tSaturation\tAll\t\t\tDirect + Thrush\t4\t24\t0.8\t3\t8\t10\t\t\t0\n";
        var first=new FleetStats[]{new FleetStats(),new FleetStats()};
        Reports.includeRows(first,"a",direct+direct.replace("Fleet","Ship")+direct.replace("Player","Other")
                +direct.replace("a\t","b\t")+split+split.replace("\tShip\t","\tHull\t")+joint);
        var player=first[0].missiles;
        var enemyMicros=first[1].missiles;
        assert player.direct==7 && player.airtime==12.5 && player.directFights==1 && player.thrushFights==0;
        assert enemyMicros.splits==4 && enemyMicros.directFights==0 && Double.isNaN(enemyMicros.launchesPerMinute());
        assert enemyMicros.thrushFights==1 && enemyMicros.peak==3 && enemyMicros.meanAirborne()==0.8;
        String overlap=joint.replace("Enemy","Player").replace("4\t24\t0.8\t3\t8","11\t66\t2.05\t6\t20.5");
        for (String rows:List.of(direct+overlap,overlap+direct)) {
            var mixed=new FleetStats[]{new FleetStats(),new FleetStats()};
            Reports.includeRows(mixed,"a",rows+split.replace("Enemy","Player"));
            var m=mixed[0].missiles;
            assert m.direct==7 && m.splits==4 && m.peak==6 && m.meanAirborne()==2.05;
            assert m.coveredFights==1 && m.directFights==1 && m.thrushFights==1;
        }
        var unfired=new FleetStats[]{new FleetStats(),new FleetStats()};
        Reports.includeRows(unfired,"a","a\tPlayer\tFleet\tAll\t\t\tDirect launchers\t0\t0\t0\t0\t0\t30\t\t\t0");
        var zero=columns(FleetStats.EXTRA,unfired[0].extraColumns());
        assert zero.get("Peak airborne").equals("0") && zero.get("Micros per battle minute").equals("0.0");
        var none=new FleetStats[]{new FleetStats(),new FleetStats()};
        var summed=new FleetStats();
        summed.addFight(first[0]); summed.addFight(unfired[0]); summed.addFight(none[0]);
        var total=summed.missiles;
        assert total.directFights==2 && total.peak==5 && total.launchesPerMinute()==10.5;
        assert total.meanAirborne()==12.5/40;
        summed.addFight(first[1]);
        assert total.launchesPerMinute()==10.5 && total.coveredFights==3 && total.thrushFights==1;
        assert total.meanAirborne()==20.5/50;
        first[0].lostDP=4; unfired[0].lostDP=10; none[0].lostDP=21;
        var fights=List.of(Fight.of(true,10,first),Fight.of(false,30,unfired),Fight.of(true,80,none));
        var batch=columns(BatchSummary.HEADER,BatchSummary.columns(fights,0));
        assert batch.get("Fights for saturation").equals("2") && batch.get("Median peak airborne").equals("2.5");
        assert batch.get("Mean DP lost per victory").equals("12.5") && batch.get("Median DP lost").equals("10.0");
        assert batch.get("Mean fight seconds").equals("40.0") && batch.get("Median fight seconds").equals("30.0");
        assert batch.get("Mean victory seconds").equals("45.0") && batch.get("Median defeat seconds").equals("30.0");
        assert batch.get("Win % low (95% Wilson)").equals("20.766") && batch.get("Win % high (95% Wilson)").equals("93.851");
        var enemy=columns(BatchSummary.HEADER,BatchSummary.columns(fights,1));
        assert enemy.get("Median peak airborne").equals("3.0") && enemy.get("Mean victory seconds").equals("30.0");
        var sweep=columns(BatchSummary.HEADER,BatchSummary.columns(fights.subList(0,1),1));
        assert sweep.get("Mean DP lost per victory").isEmpty() && sweep.get("Mean victory seconds").isEmpty();
        assert sweep.get("Win % low (95% Wilson)").equals("0.0");
    }

    private static void emp() {
        var stats=new FleetStats[]{new FleetStats(),new FleetStats()};
        String row="a\ts\tShip\t%s\tGun\tt\tTarget\t%s\tCRUISER\tEMP_ARC\tThrough shield\t3\t42\t2\t1\t1\t2";
        for (String from:List.of("Player","Enemy","Other")) for (String to:List.of("Player","Enemy","Other"))
            Reports.includeRows(stats,"a",row.formatted(from,to));
        for (var side:stats) assert side.pierce==42 && side.weapons==2 && side.engines==1;
        String player=row.formatted("Player","Enemy");
        Reports.includeRows(stats,"a",player.replace("CRUISER","FIGHTER")+"\n"+player.replace("Through shield","Unknown")
                +"\n"+player.replace("Through shield","Exposed").replace("\t42\t","\t84\t"));
        var s=stats[0];
        assert s.trackedEMP==168 && s.throughPercent()==25 && s.unknownPercent()==25;
        assert s.piercingHits==3 && s.piercingWeapons==2 && s.piercingEngines==1;
        assert s.piercingMixedWeapons==1 && s.piercingMixedEngines==2;
        assert s.mixedWeapons==3 && s.mixedEngines==6 && s.weapons==6 && s.engines==3;
    }

    private static Ship ship(int dp,ShipStatus status) {
        return new Ship("id","Test",HullSize.FRIGATE,"Ship",100,80,0,dp,"","id",status,"",0);
    }

    private static void ships() {
        var hits=new Stats();
        var source=ship(10,ShipStatus.DISABLED);
        hits.fighter=63;
        hits.shield=10; hits.armor=20; hits.hull=30; hits.emp=100;
        var s=new FleetStats();
        s.field(source,60,hits);
        s.field(ship(20,ShipStatus.RETREATED),30,hits);
        s.field(ship(50,ShipStatus.NOT_FIELDED),45,hits);
        s.field(ship(0,ShipStatus.DESTROYED),20,hits);
        s.field(ship(10,ShipStatus.OK),0,hits);
        assert s.fieldedDP==40 && s.lostDP==10 && s.dpLossPercent()==25;
        assert s.zeroDP==1 && s.zeroDPLost==1 && s.retreated==1;
        assert s.dpSeconds==1200 && s.dpDamage==120 && s.damagePerDPMinute()==6;
        assert s.deployed==110 && s.disabled==1 && s.destroyed==1;
    }
}
