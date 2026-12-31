package blackbox;

import blackbox.BatchReport.*;
import blackbox.Reports.Stats;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import data.scripts.combatanalytics.data.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

final class BatchHistoryTests {
    // Called with RC10's real common-file API pointed at the build's disposable save directory.
    static void run(Path root) throws Exception {
        var settings=Global.getSettings();
        var file=root.resolve(BatchHistory.FILE+".data");
        assert !Files.exists(file);
        var history=new BatchHistory();
        var roster=new ArrayList<Ship>();
        var damage=new HashMap<String,Stats>();
        var time=new HashMap<String,Double>();
        var fire=new HashMap<Weapon,Stats>();
        FleetStats[] battle={new FleetStats(),new FleetStats()};
        for (int i=0;i<48;i++) {
            String id="ship"+i,hull="Class "+i;
            int side=i%2;
            ShipStatus status=i<2?ShipStatus.NOT_FIELDED:i==2?ShipStatus.RETREATED:i==3?ShipStatus.DESTROYED:ShipStatus.OK;
            roster.add(new Ship(id,"Test",i==4?HullSize.FIGHTER:HullSize.FRIGATE,hull,100,80,side,6,"",id,status,"",0));
            if (i<5) continue;
            var s=new Stats();
            s.shield=9876.125;
            s.hull=12345.75;
            s.armor=600.5;
            s.emp=i;
            s.fighter=7;
            s.fighterArmor=3;
            s.fighterShields=1;
            s.fighterKills=2;
            s.kills=i%4;
            s.interceptions=5;
            time.put(id,74.125);
            damage.put(id,s);
            battle[side].add(s);
            for (int j=0;j<5;j++) fire.put(new Weapon(new Hull(side,hull,id),"Weapon "+j),s);
        }
        battle[0].retreated=1;
        battle[1].destroyed=1;
        var m=battle[0].missiles;
        m.direct=100;
        m.directFights=m.thrushFights=m.coveredFights=1;
        m.directSeconds=m.coveredSeconds=95.5;
        m.peak=12;
        m.splits=33;
        m.airtime=123.25;
        battle[1].fieldedDP=30;
        battle[1].lostDP=6;
        battle[1].dpSeconds=123.5;
        battle[1].dpDamage=350;
        battle[1].pierce=332.5;
        battle[1].trackedEMP=665;
        battle[1].unknownEMP=100;
        battle[1].piercingMixedWeapons=2;
        battle[1].engines=3;
        battle[1].empByWeapon.put("Weapon 0",new FleetStats.Disables(1,2));
        var combat=new CombatResult("test","Test","Roster",1,new Damage[0],95.5f,CombatGoal.BATTLE,roster);
        String[] flags={"ship6","ship7"};
        long work=0,write=0;
        for (int i=1;i<=6;i++) {
            var report=new BatchReport(new Setup(i,"Aéro","Ordo",500,400,2,"Random",true,false));
            long start=System.nanoTime();
            for (int j=0;j<500;j++) {
                report.record(combat,Fight.of(j%4!=0,combat.combatDurationSeconds,battle),battle,damage,time,fire);
                report.recordSettings(combat,flags,47.75,true);
            }
            long end=System.nanoTime();
            assert history.remember(report);
            if (i>1) {
                work+=end-start;
                write+=System.nanoTime()-end;
            }
        }
        long start=System.nanoTime();
        var reload=new BatchHistory();
        var reports=reload.recent();
        long read=System.nanoTime()-start;
        assert reports.size()==5 && reports.get(4).setup.started()==2;
        var newest=reports.get(0);
        assert newest.setup.started()==6 && newest.setup.player().equals("Aéro");
        assert newest.played()==500 && newest.wins==375 && newest.seconds==47750 && newest.winRate()==75;
        assert newest.fights.get(499).enemy().destroyed()==1 && newest.lossesInWins==0;
        assert newest.ships.size()==45 && newest.weapons.size()==215;
        assert newest.ships.get(new Hull(0,"Class 2","ship2")).survival()==100;
        assert newest.ships.get(new Hull(1,"Class 3","ship3")).survival()==0;
        var missiles=newest.totals[0].missiles;
        assert missiles.airtime==123.25*500 && newest.totals[1].engines==1500;
        assert missiles.directFights==500 && missiles.directSeconds==47750 && missiles.direct==50000;
        assert missiles.coveredFights==500 && missiles.coveredSeconds==47750 && missiles.thrushFights==500;
        assert missiles.peak==12 && missiles.splits==16500;
        assert newest.fights.get(7).player().peak()==12 && newest.fights.get(7).enemy().peak()==-1;
        assert newest.fights.get(7).enemy().dpLost()==6 && newest.totals[1].dpLossPercent()==20;
        assert newest.fights.get(7).enemy().lossPercent()==20 && newest.effectiveSpeed()==2;
        assert newest.voice.equals(MenuGreetings.report("test")) && newest.enemyDeploy.equals("On");
        assert newest.flagships[0].equals("Test (Class 6)") && newest.flagships[1].equals("Test (Class 7)");
        assert newest.ships.containsKey(new Hull(0,"Class 6","ship6"));
        assert newest.topEMP(1).get(0).disables().equals(new FleetStats.Disables(500,1000));
        assert newest.totals[1].throughPercent()==50 && newest.totals[1].piercingMixedWeapons==1000;
        assert newest.ships.get(new Hull(1,"Class 5","ship5")).total.fighterDamage()==5500;
        assert newest.weapons.get(new Weapon(new Hull(1,"Class 5","ship5"),"Weapon 0")).interceptions==2500;
        assert newest.weapons.get(new Weapon(new Hull(1,"Class 5","ship5"),"Weapon 0")).fighterKills==1000;
        var table=new PerformanceTable();
        var rows=table.rows(newest,0,false);
        assert Double.isNaN(rows.get(rows.size()-1).group().perMinute());
        table.sortBy(PerformanceTable.Column.RATE);
        assert Double.isNaN(table.rows(newest,0,false).get(rows.size()-1).group().perMinute());
        assert Files.size(file)<1_048_576;
        System.out.printf(Locale.ROOT,"Batch Intel: 5 x 500 fights, %d bytes, %.3f ms per fight, %.1f ms per write, %.1f ms reload.%n",
                Files.size(file),work/2_500_000_000d,write/5_000_000d,read/1_000_000d);

        var saved=new org.json.JSONObject(Files.readString(file)).put("version",4);
        settings.writeTextFileToCommon(BatchHistory.FILE,saved.toString());
        var fresh=new BatchHistory();
        assert fresh.recent().isEmpty();
        assert fresh.remember(newest) && new BatchHistory().recent().size()==1;

        var large=new BatchReport(new Setup(7,"Test","Rerolls",10,400,2,"Off",false,true));
        large.add(newest.fights.get(0));
        for (int i=0;i<6500;i++) large.weapons.put(new Weapon(new Hull(0,"Class "+i,"ship"+i),"Heavy ".repeat(24)+i),battle[0]);
        assert reload.remember(large);
        assert Files.size(file)<1_048_576 && Files.readString(file).startsWith("z");
        assert new BatchHistory().recent().get(0).weapons.size()==6500;
        settings.writeTextFileToCommon(BatchHistory.FILE,"broken");
        assert reload.recent().size()==5 && new BatchHistory().recent().isEmpty();
    }
}
