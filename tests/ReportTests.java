package blackbox;

import blackbox.BatchReport.*;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import data.scripts.combatanalytics.data.*;
import java.util.*;

import static blackbox.Tests.*;

final class ReportTests {
    static void run(Batch stopped,InteractionDialogAPI dialog) throws Exception {
        String dir=stopped.report.output.path();
        assert dir.matches("Black Box Files/Battle Reports/\\d{4}-\\d{2}-\\d{2} \\d{2}-\\d{2}-\\d{2} - Campaign fleet vs Test( \\(\\d+\\))?/");
        assert !files.containsKey(dir+"Report.html");
        assert stopped.report.finish(2).startsWith("Open Report.html");
        var paths=new HashSet<String>();
        for (String path:files.keySet()) if (path.startsWith(dir)) paths.add(path.substring(dir.length()));
        assert paths.equals(Set.of("Report.html","DCR/001.tsv","DCR/002.tsv","Data/batch.tsv","Data/runs.tsv",
                "Data/weapons.tsv","Data/ships.tsv","Data/fleets.tsv")):paths;
        String html=files.get(dir+"Report.html");
        assert html.contains("Stopped during fight 3 of 3") && html.contains("Top weapons by EMP damage");
        assert !html.contains("Micromissile saturation") && !html.contains("Weapons by missile kills");
        assert !html.contains("@@") && !html.contains(">NaN") && !html.contains(">Infinity");
        assert html.contains("data:image/png;base64,") && !html.contains("<script") && !html.contains("download");
        assert files.get(dir+"Data/batch.tsv").lines().count()==3;
        var runs=files.get(dir+"Data/runs.tsv").lines().skip(1).toList();
        for (String line:runs) {
            var c=line.split("\t",-1);
            String key=c[0]+"\t"+c[1]+"\t"+c[2]+"\t";
            assert files.get(dir+"Data/fleets.tsv").contains(key+c[7]);
            if (c[7].isEmpty()) {
                assert c[6].isEmpty() && !files.get(dir+"Data/ships.tsv").contains(key);
            } else {
                assert files.get(dir+c[6]).contains(c[2]);
                assert files.get(dir+"Data/ships.tsv").contains(key+c[7]);
            }
        }
        var enemy=new FleetChoice("test","<script> & @@icon@@ / ..: $9 \\ 𝛂",List.of(fleet(true)),"");
        var rolling=new Batch(enemy,50,2,true,false,ObjectiveLayout.OFF,null,false);
        for (int i=0;i<21;i++) {
            rolling.launch(dialog);
            rolling.attached=true;
            checkReport(rolling,false);
        }
        assert !rolling.report.output.path().contains("..") && !rolling.report.output.path().contains(":");
        assert rolling.report.finish(21).startsWith("Open Report.html");
        String page=files.get(rolling.report.output.path()+"Report.html");
        assert page.contains("Stopped after 21 of 50 fights.") && page.contains("&lt;script&gt; &amp; @@icon@@");
        assert !page.contains("<script>") && !page.contains(">NaN") && !page.contains(">Infinity");
        assert page.indexOf("<h2>Fleet comparison")>0 && page.indexOf(">001</th>")>page.indexOf("<h2>Fleet comparison");
        for (var table:List.of("fleets","ships","runs"))
            assert files.get(rolling.report.output.path()+"Data/"+table+".tsv").contains("21\tLOSS\ttest20\t");
        splitTables();
        largeWeapons(dialog);
        observations();
        refits();
        longBatch();
        System.out.println("Report folders, relative DCR paths, all five tables, checkpoints, HTML and 500 fights passed.");
    }

    private static void largeWeapons(InteractionDialogAPI dialog) throws Exception {
        var enemy=new FleetChoice("test","Large arsenal",List.of(fleet(true)),"");
        var batch=new Batch(enemy,3,2,true,false,ObjectiveLayout.OFF,null,false);
        String base=batch.report.output.path()+"Data/weapons";
        for (int i=0;i<2;i++) {
            batch.launch(dialog);
            batch.attached=true;
            if (i==1) {
                for (int j=0;j<3;j++)
                    batch.report.result().weapons.put(new Weapon(new Hull(0,"Vapor","vapor"),"X".repeat(305000)+j),new Reports.Stats());
            }
            checkReport(batch,true);
        }
        assert !files.containsKey(base+"_part002.tsv");
        assert batch.report.finish(2).startsWith("Open Report.html");
        assert files.get(base+".tsv").lines().count()+files.get(base+"_part002.tsv").lines().count()==6;
    }

    private static void splitTables() throws Exception {
        var output=ExportFiles.reports(1234,"Table");
        var table=new ReportTable(output,"parts/ships","Run\tName");
        String row="船".repeat(9000)+"\r\n";
        for (int n=1;n<=220;n++) {
            table.add(n+"\t",new StringBuilder(row));
            if (n%20==0) table.flush();
        }
        table.flush();
        int n=0;
        for (String name:List.of("ships","ships_part002","ships_part003")) {
            String part=files.get(output.path()+"parts/"+name+".tsv");
            assert part.length()<=ExportFiles.PART_SIZE && part.endsWith("\r\n") && part.startsWith("Run\tName\r\n");
            for (String line:part.lines().skip(1).toList()) assert (line+"\r\n").equals(++n+"\t"+row);
        }
        assert n==220;
    }

    private static Fight win(double seconds,int dp) {
        return new Fight(true,seconds,new Side(1,0,0,dp,-1,100),new Side(0,0,0,0,-1,0));
    }

    private static void observations() {
        var quick=win(316.522,62);
        var cheap=win(366.041,19);
        var loss=new Fight(false,120,quick.player(),quick.enemy());
        assert BatchSummary.costNote(List.of(loss,win(352,43),quick,cheap)).equals(
                "The quickest win cost the most. You lost 62 DP in fight 3 (5:17) and 19 DP in fight 4 (6:06).");
        assert BatchSummary.costNote(List.of(quick)).isEmpty();
        assert BatchSummary.costNote(List.of(quick,cheap,win(317.0,41))).isEmpty();
        assert BatchSummary.costNote(List.of(quick,cheap,win(345,62))).isEmpty();
        assert BatchSummary.costNote(List.of(quick,cheap,win(345,19))).endsWith("fight 1 (5:17).");
    }

    private static void refits() throws Exception {
        for (String name:List.of("Hot","Cold","<Hot> & @@icon@@ $1")) {
            var report=new BatchReport(new Setup(123,name,"Glacier",20,400,2,"Off",false,false));
            report.voice="Test";
            report.enemyDeploy="On";
            report.flagships[0]="One (Vapor)";
            report.flagships[1]="Two (Haze)";
            for (int i=0;i<20;i++) report.add(win(60,40));
            String html=new HtmlReport(report).render();
            String label=name.startsWith("<")?"&lt;Hot&gt; &amp; @@icon@@ $1":name;
            assert html.contains("<title>Black Box / "+label+" vs Glacier / ");
            assert html.contains("<h1>"+label+" <small>vs</small> <span>Glacier</span></h1>");
            assert html.contains("Objectives Off");
            assert html.indexOf(">020</th>")>0 && html.indexOf("<h2>Fleet comparison")>html.indexOf(">020</th>");
        }
    }

    private static void longBatch() throws Exception {
        var report=new BatchReport(new Setup(123,"Your fleet","Enemy",500,400,2,"Off",false,false));
        var page=new HtmlReport(report);
        var combat=new CombatResult("test","Test","Roster",1,new Damage[0],95.5f,CombatGoal.BATTLE,List.of());
        for (int i=0;i<500;i++) {
            report.add(win(60,40));
            report.recordSettings(combat,new String[2],30,false);
        }
        var fleet=report.totals[0];
        fleet.lostDP=20000;
        fleet.fieldedDP=50000;
        fleet.emp=100;
        fleet.empRow("id\ts\tShip\tPlayer\tTest\tt\tTarget\tEnemy\tCRUISER\tEMP_ARC\tThrough shield\t3\t100\t1\t2\t3\t1".split("\t"));
        fleet.interceptions=42;
        fleet.missiles.splits=3;
        fleet.missiles.thrushFights=fleet.missiles.coveredFights=1;
        fleet.missiles.coveredSeconds=60;
        fleet.missiles.airtime=15;
        fleet.missiles.peak=3;
        for (String hull:List.of("Vapor","Haze")) {
            var stats=new Reports.Stats();
            stats.emp=50;
            stats.interceptions=21;
            report.weapons.put(new Weapon(new Hull(0,hull,hull),"Test"),stats);
        }
        String text=page.render();
        int previous=text.indexOf("<h2>Fleet comparison");
        assert text.indexOf("<h2>Your fleet")>0 && previous>text.indexOf("<h2>Your fleet");
        for (int i=1;i<=500;i++) {
            int row=text.indexOf(">"+Reports.number(i)+"</th>",previous);
            assert row>previous;
            previous=row;
        }
        assert text.contains("40 of 100 deployed DP lost (40.0%)");
        assert text.contains("Micromissile saturation") && text.contains("Thrush splits") && !text.contains(">Direct launches</th>");
        assert text.contains("42 intercepted") && text.contains("100</td><td>100.0%</td><td>3</td><td>4</td>");
        assert text.length()<1_048_576;
    }
}
