package blackbox.dcr;

import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import data.scripts.combatanalytics.ExportCheck;
import data.scripts.combatanalytics.IntelCombatReport;
import data.scripts.combatanalytics.SerializationManager;
import java.util.*;

/** Real DCR serialization and Intel table hooks, with a disposable sector. */
public final class CampaignReportTests {
    public static void capture(String id,String micros,String emp) {
        CombatDetails.capture(id,micros,emp);
    }

    public static void checkSimulation(BlackBoxIntel entry) throws Exception {
        for (int i=0;i<70;i++) CampaignReports.load("other"+i);
        var micros=MissileReports.summary(entry);
        assert micros.player().direct==7*9000 && micros.player().directSeconds==3;
        assert micros.player().airtime==12.5*9000 && micros.player().coveredFights==1;
        String text=summary(entry);
        assert text.contains("Player micros") && !text.contains("Enemy micros") : text;
        assert CampaignReports.load("test0").equals(CombatDetails.EMPTY);
    }

    private static void reload() {
        CampaignReports.onLoad();
        SerializationManager.onGameLoad();
    }

    private static int height(IntelCombatReport entry) throws Exception {
        var method=IntelCombatReport.class.getDeclaredMethod("computeSummaryHeight",List.class);
        method.setAccessible(true);
        return (int)method.invoke(entry,List.of());
    }

    private static String summary(IntelCombatReport entry) throws Exception {
        var read=IntelCombatReport.class.getDeclaredMethod("getTransientData");
        read.setAccessible(true);
        var data=read.invoke(entry);
        var text=new StringBuilder();
        var tooltip=EmpRegression.mock(TooltipMakerAPI.class,(k,a)->{
            if (k.equals("addPara")) {
                text.append(a[0]);
                if (a[a.length-1] instanceof Object[] values) text.append(Arrays.toString(values));
                text.append('\n');
            }
            return null;
        });
        var build=IntelCombatReport.class.getMethod("buildSummaryStatsTable",TooltipMakerAPI.class,float.class,data.getClass());
        build.invoke(entry,tooltip,900f,data);
        return text.toString();
    }

    public static void run(FactionAPI faction,Map<String,Object> save,Map<String,String> files) throws Exception {
        var before=Map.copyOf(files);
        String id="separate";
        String micros=id+"\tPlayer\tFleet\tAll\t\t\tDirect launchers\t11\t330\t3\t5\t6\t2\t\t\t0\r\n";
        String emp=id+"\ta\tÉcho\tPlayer\tGun\tb\tTwo\tEnemy\tDESTROYER\tEMP_ARC\tThrough shield\t1\t42\t2\t1\t0\t0\r\n";
        capture(id,micros,emp);
        var combat=EmpRegression.fighterDamage();
        SerializationManager.saveCombatResult(combat);
        assert !SerializationManager.dataIsCorrupt && save.containsKey(CampaignReports.KEY) : save.keySet();
        var sections=(Map<?,?>)save.get(CampaignReports.KEY);
        assert sections.size()==1 && sections.get(id) instanceof String packed && !packed.contains("Direct launchers");
        String full=ExportCheck.tsv(List.of(combat));
        assert full.contains(micros) && full.endsWith(emp);

        reload();
        var restored=SerializationManager.getSavedCombatResults(Set.of(id)).get(0);
        assert restored!=combat;
        assert CombatDetails.of(restored).equals(new CombatDetails(micros,emp));
        assert ExportCheck.tsv(List.of(restored)).equals(full);
        var ordinary=new IntelCombatReport(faction,restored);
        assert ordinary.isValid();
        String ui=summary(ordinary);
        assert ui.contains("Player micros") && ui.contains("[11, 330, 3.0, 5]") && !ui.contains("Enemy micros") : ui;
        assert ui.contains("Fighters") && ui.contains("[60, 6]") : ui;

        // DCR can allocate a new ID at save time. Leave the first fight intact.
        capture(id,"",emp);
        var duplicate=EmpRegression.result(id);
        SerializationManager.saveCombatResult(duplicate);
        assert !duplicate.combatId.equals(id);
        reload();
        assert CombatDetails.of(duplicate).emp().equals(emp.replace(id,duplicate.combatId));
        assert CombatDetails.of(duplicate).missiles().isEmpty();
        var noLaunchers=new IntelCombatReport(faction,duplicate);
        assert !summary(noLaunchers).contains(" micros");
        assert height(ordinary)==height(noLaunchers)+21;
        assert CampaignReports.load(id).missiles().equals(micros);

        capture("idle","idle\tEnemy\tFleet\tAll\t\t\tDirect launchers\t0\t0\t0\t0\t0\t60\t\t\t0\r\n","");
        var idle=EmpRegression.result("idle");
        SerializationManager.saveCombatResult(idle);
        reload();
        String zeros=summary(new IntelCombatReport(faction,idle));
        assert zeros.contains("Enemy micros") && zeros.contains("[0, 0, 0.0, 0]") && !zeros.contains("Player micros") : zeros;
        assert !ExportCheck.tsv(List.of(idle)).contains("EMP damage by target");

        var combined=new IntelCombatReport(restored,duplicate,idle);
        var totals=MissileReports.summary(combined);
        assert totals.player().directSeconds==2 && totals.enemy().directSeconds==60;
        String mixed=summary(combined);
        assert mixed.contains("[11, 330, 3.0, 5]") && mixed.contains("[0, 0, 0.0, 0]") : mixed;
        assert height(combined)==height(noLaunchers)+42;

        capture("thrush","thrush\tPlayer\tShip\tH\ts\tShip\tThrush splits\t5\t30\t0.6\t4\t6\t10\t\t\t0\r\n"
                +"thrush\tPlayer\tSaturation\tAll\t\t\tDirect + Thrush\t5\t30\t0.6\t4\t6\t10\t\t\t0\r\n","");
        var thrush=EmpRegression.result("thrush");
        SerializationManager.saveCombatResult(thrush);
        reload();
        var alone=new IntelCombatReport(faction,thrush);
        String children=summary(alone);
        assert children.contains("Thrush splits") && children.contains("[5, 0.6, 4]") && !children.contains("/min") : children;
        assert height(alone)==height(ordinary);
        var both=new IntelCombatReport(restored,thrush,idle);
        String all=summary(both);
        assert all.contains("[11, 330, 5, 1.0, 5]") && all.contains("[0, 0, 0.0, 0]") : all;
        assert height(both)==height(combined);

        // DCR clears its saved list before rewriting the survivors on campaign load.
        SerializationManager.clearSavedData();
        SerializationManager.saveCombatResults(List.of(restored));
        assert sections.keySet().equals(Set.of(id)) : sections.keySet();
        reload();
        assert ExportCheck.tsv(SerializationManager.getAllSavedCombatResults()).equals(full);
        var copy=new HashMap<>(save);
        save.clear();
        reload();
        assert CampaignReports.load(id).equals(CombatDetails.EMPTY);
        save.putAll(copy);
        reload();
        assert MissileReports.summary(new IntelCombatReport(faction,restored)).player().direct==11;
        SerializationManager.clearSavedData();
        CampaignReports.prune();
        assert !save.containsKey(CampaignReports.KEY);
        assert files.equals(before) : "Unexpected file written during campaign reporting";
        System.out.println("Campaign DCR summary, fighter damage, EMP, reload, duplicate ID and trimming passed.");
    }
}
