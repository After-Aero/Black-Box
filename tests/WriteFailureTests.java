package blackbox;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.SettingsAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import java.util.List;

import static blackbox.Tests.*;

final class WriteFailureTests {
    private static final class Fault {
        final String suffix;
        int failures;
        Fault(String suffix) { this.suffix=suffix; }

        SettingsAPI settings(boolean persistent) {
            return stub(SettingsAPI.class,(k,a)->switch(k) {
                case "writeTextFileToCommon" -> {
                    String path=(String)a[0];
                    if (path.endsWith(suffix) && (persistent || failures==0)) {
                        failures++;
                        if (suffix.equals("ships.tsv")) throw new IllegalStateException("Injected write limit");
                        // RC10's final rename can fail without throwing, even over an old file.
                        files.put(path+".data.inprogress",(String)a[1]);
                    } else {
                        files.remove(path+".data.inprogress");
                        files.put(path,(String)a[1]);
                    }
                    yield null;
                }
                case "fileExistsInCommon" -> files.containsKey(a[0]);
                case "readTextFileFromCommon" -> files.get(a[0]);
                case "openStream" -> asset((String)a[0]);
                default -> null;
            });
        }
    }

    static void run(InteractionDialogAPI dialog) throws Exception {
        for (int n=1;n<=2;n++) {
            for (String file:List.of("DCR/"+Reports.number(n)+".tsv","runs.tsv","batch.tsv","ships.tsv","fleets.tsv","weapons.tsv"))
                attempt(dialog,n,file,false);
        }
        attempt(dialog,2,"runs_part002.tsv",false);
        attempt(dialog,2,"weapons_part002.tsv",false);
        attempt(dialog,2,"batch.tsv",true);
        attempt(dialog,2,"Report.html",true);
        System.out.println("First and later export failures, retries, split tables, persistent failure and HTML fallback passed.");
    }

    private static void attempt(InteractionDialogAPI dialog,int n,String file,boolean persistent) throws Exception {
        var b=new Batch(new FleetChoice("test","Disk test",List.of(fleet(true)),""),2,2,true,false,ObjectiveLayout.OFF,null,false);
        String dir=b.report.output.path();
        boolean runs=file.startsWith("runs"), rejected=runs || file.startsWith("DCR/");
        for (int i=1;i<=n;i++) {
            b.launch(dialog);
            b.attached=true;
            if (file.equals("runs_part002.tsv")) b.layout="x".repeat(250000);
            if (i<n) checkReport(b,true,"first");
        }
        if (file.equals("weapons_part002.tsv")) for (int i=0;i<3;i++)
            b.report.result().weapons.put(new BatchReport.Weapon(new BatchReport.Hull(0,"Vapor","vapor"),"X".repeat(305000)+i),new Reports.Stats());
        var settings=Global.getSettings();
        var fault=new Fault(file);
        int expected=rejected?n-1:n;
        try {
            Global.setSettings(fault.settings(persistent));
            checkReport(b,false,"last");
            assert b.completed==expected && b.report.result().played()==expected:file;
            assert b.report.result().wins==n-1;
            assert (b.stopped==null)==file.equals("Report.html"):file;
            String message=b.report.finish(b.completed);
            assert fault.failures==(persistent && file.equals("batch.tsv")?2:1):file;
            assert files.containsKey(dir+"Report.html")==(!persistent && !rejected):message;
            if (persistent || rejected) assert message.contains(file.substring(file.lastIndexOf('/')+1)):message;
            else assert message.startsWith("Open Report.html"):message;
            for (String table:List.of("runs","ships","fleets")) {
                String text=files.getOrDefault(dir+"Data/"+table+".tsv","");
                assert text.contains("\tlast\t")==!rejected:table+"/"+file;
                if (table.equals("runs")) assert text.lines().count()==(expected==0?0:1+2*expected):text.length();
            }
            if (expected>0 && !persistent) assert files.get(dir+"Data/batch.tsv").contains("Player\t"+expected+"\t"+(n-1)+"\t");
        } finally { Global.setSettings(settings); }
    }

    // Run under PatchLib so the extra EMP and missile sections really split the DCR report.
    static void split(InteractionDialogAPI dialog,String missiles,String emp) throws Exception {
        var b=new Batch(new FleetChoice("test","Disk test",List.of(fleet(true)),""),3,2,true,false,ObjectiveLayout.OFF,null,false);
        b.launch(dialog);
        b.attached=true;
        checkReport(b,true,"complete");
        b.launch(dialog);
        b.attached=true;
        blackbox.dcr.CampaignReportTests.capture("test0",missiles,emp);
        var settings=Global.getSettings();
        var fault=new Fault("002_part002.tsv");
        try {
            Global.setSettings(fault.settings(false));
            checkReport(b,false,"test0");
        } finally { Global.setSettings(settings); }
        assert fault.failures==1 && files.containsKey(b.report.output.path()+"DCR/002_part001.tsv");
        assert b.completed==1 && b.report.result().played()==1 && b.report.result().wins==1;
        assert b.report.finish(b.completed).contains(fault.suffix);
        assert !files.containsKey(b.report.output.path()+"Report.html");
        for (String file:List.of("runs","ships","fleets"))
            assert !files.get(b.report.output.path()+"Data/"+file+".tsv").contains("test0");
        assert SessionIntel.finish(b).contains("compare");
        var saved=new BatchHistory().recent().get(0);
        assert saved.played()==1 && saved.exportIssue.contains(fault.suffix);
        var screen=new BatchIntelTests.Screen(700);
        screen.open(new BatchIntel(saved),BatchIntel.Tab.REPORT);
        assert screen.text.toString().contains(fault.suffix) && !screen.text.toString().contains("Full details in the TSV");
    }
}
