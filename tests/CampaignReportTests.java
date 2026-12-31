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

    public static void checkSimulation(BlackBoxIntel entry) {
        for (int i=0;i<70;i++) CampaignReports.load("other"+i);
        assert MissileReports.summary(entry).player().count()==7*9000;
        assert CampaignReports.load("test0").equals(CombatDetails.EMPTY);
    }

    private static void reload() {
        CampaignReports.onLoad();
        SerializationManager.onGameLoad();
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
        assert ui.contains("Player micros") && ui.contains("[11,") && ui.contains("Enemy micros") : ui;
        assert ui.contains("Fighters") && ui.contains("[60, 6]") : ui;

        // DCR can allocate a new ID at save time. Leave the first fight intact.
        capture(id,"",emp);
        var duplicate=EmpRegression.result(id);
        SerializationManager.saveCombatResult(duplicate);
        assert !duplicate.combatId.equals(id);
        reload();
        assert CombatDetails.of(duplicate).emp().equals(emp.replace(id,duplicate.combatId));
        assert CombatDetails.of(duplicate).missiles().isEmpty();
        assert !summary(new IntelCombatReport(faction,duplicate)).contains(" micros");
        assert CampaignReports.load(id).missiles().equals(micros);

        capture("idle","idle\tEnemy\tFleet\tAll\t\t\tDirect launchers\t0\t0\t0\t0\t0\t60\t\t\t0\r\n","");
        var idle=EmpRegression.result("idle");
        SerializationManager.saveCombatResult(idle);
        reload();
        String zeros=summary(new IntelCombatReport(faction,idle));
        assert zeros.contains("Enemy micros") && zeros.contains("[0, 0,") : zeros;
        assert !ExportCheck.tsv(List.of(idle)).contains("EMP damage by target");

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
        assert MissileReports.summary(new IntelCombatReport(faction,restored)).player().count()==11;
        SerializationManager.clearSavedData();
        CampaignReports.prune();
        assert !save.containsKey(CampaignReports.KEY);
        assert files.equals(before) : "Unexpected file written during campaign reporting";
        System.out.println("Campaign DCR summary, fighter damage, EMP, reload, duplicate ID and trimming passed.");
    }
}
