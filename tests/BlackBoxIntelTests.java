package blackbox;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.comm.CommMessageAPI.MessageClickAction;
import com.fs.starfarer.api.campaign.comm.IntelInfoPlugin;
import com.fs.starfarer.api.campaign.comm.IntelManagerAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.ui.LabelAPI;
import data.scripts.combatanalytics.IntelCombatReport;
import data.scripts.combatanalytics.SerializationManager;
import data.scripts.combatanalytics.data.*;
import blackbox.dcr.BlackBoxIntel;
import blackbox.dcr.CampaignReportTests;
import java.util.*;
import static blackbox.Tests.*;

/** Runs with the actual PatchLib agent and DCR jar, in a disposable sector. */
public final class BlackBoxIntelTests {
    private static String label(IntelInfoPlugin entry) {
        return label(entry,IntelInfoPlugin.ListInfoMode.INTEL);
    }

    private static String label(IntelInfoPlugin entry,IntelInfoPlugin.ListInfoMode mode) {
        var text=new StringBuilder();
        var tip=stub(TooltipMakerAPI.class,(k,a)->{
            if (k.equals("addPara") || k.equals("addSectionHeading")) {
                text.append(a.length<4?a[0]:String.format((String)a[0],(Object[])a[3])).append(' ');
                return stub(LabelAPI.class,(s,x)->null);
            }
            return null;
        });
        if (mode==IntelInfoPlugin.ListInfoMode.IN_DESC) entry.createSmallDescription(tip,325f,400f);
        else entry.createIntelInfo(tip,mode);
        return text.toString();
    }

    public static void run() throws Exception {
        var original=fleet(true);
        setup(original);
        var listeners=Global.getSector().getListenerManager();
        var entries=new ArrayList<IntelInfoPlugin>();
        var manager=stub(IntelManagerAPI.class,(k,a)->switch(k) {
            case "addIntel" -> {
                assert a.length==2 && (boolean)a[1] : "Campaign notification";
                var report=(IntelInfoPlugin)a[0];
                assert !entries.contains(report);
                report.setPlayerVisibleTimestamp(42L);
                entries.add(report);
                yield null;
            }
            case "removeIntel" -> entries.remove(a[0]);
            default -> null;
        });
        var ui=new com.fs.starfarer.campaign.comms.IntelTabData();
        Global.setSector(stub(SectorAPI.class,(k,a)->switch(k) {
            case "getIntelManager" -> manager;
            case "getIntel" -> ui;
            case "getPlayerFleet" -> original;
            case "getPlayerFaction" -> original.getFaction();
            case "getClock" -> stub(CampaignClockAPI.class,(s,x)->null);
            case "getListenerManager" -> listeners;
            case "getPersistentData" -> campaignSettings;
            default -> null;
        }));
        var plugin=new BlackBox();
        plugin.onGameLoad(false);
        var faction=original.getFaction();
        CampaignReportTests.run(faction,campaignSettings,files);
        var campaign=new CombatResult("campaign","Test","Patrol",1234,new Damage[0],60,CombatGoal.BATTLE,List.of());
        SerializationManager.saveCombatResult(campaign);
        var ordinary=new IntelCombatReport(faction,campaign);
        assert ordinary.isValid() && !campaignSettings.isEmpty();
        var saved=Map.copyOf(campaignSettings);
        var enemy=new FleetChoice("test","Third Strike",List.of(fleet(true)),"");
        var batch=new Batch(enemy,3,2,true,false,ObjectiveLayout.RANDOM,null,false);
        var dialog=stub(InteractionDialogAPI.class,(s,x)->null);
        // Each section fits alone. Together they used to drop EMP without failing the export.
        String micros="test0\tPlayer\tFleet\tAll\t\t\tDirect launchers\t7\t0\t0\t0\t12.5\t3\t\t\t0\r\n".repeat(9000);
        String emp="test0\ts\tShip\tPlayer\tGun\tt\tTarget\tEnemy\tCRUISER\tEMP_ARC\tThrough shield\t1\t42\t2\t1\t0\t0\r\n".repeat(7500);
        CampaignReportTests.capture("test0",micros,emp);
        // Deny the first split report, then restore write access before fight two and the Intel re-export.
        String denied=batch.report.output.path();
        assert denied.startsWith("Black Box Exports/Reports/");
        for (int i=0;i<3;i++) {
            batch.launch(dialog);
            batch.attached=true;
            if (i<2) {
                readOnlyMods=i==0;
                try { checkReport(batch,i==0); }
                finally { readOnlyMods=false; }
            }
            else {
                batch.stopped="Cancelled";
                batch.exportResult(null,null);
            }
        }
        assert entries.size()==2 : entries;
        var first=(BlackBoxIntel)entries.get(0);
        assert first.getIntelTags(null).equals(Set.of("Black Box"));
        assert first.isValid() && !first.isNew() && !first.shouldRemoveIntel();
        assert label(first).matches("Third Strike Your side +Campaign fleet / A\tB Run 01/03 +Victory +1:00 ") : label(first);
        assert label(entries.get(1)).contains("Defeat");
        assert first._combatResultIds.equals(Set.of("test0"));
        // Exercise the same data lookup DCR uses when opening the large report.
        var read=IntelCombatReport.class.getDeclaredMethod("getTransientData");
        read.setAccessible(true);
        var data=read.invoke(first);
        var field=data.getClass().getDeclaredField("CombatResults");
        field.setAccessible(true);
        CombatResult result=(CombatResult)((List<?>)field.get(data)).get(0);
        assert result.combatId.equals("test0") && result.weaponShipDamages[0].hullDamage==30;
        assert files.keySet().stream().noneMatch(name->name.contains("DCR_Micros_") || name.contains("DCR_EMP_"));
        CampaignReportTests.checkSimulation(first);
        checkSplitReport(batch,first,result,micros,emp);
        assert campaignSettings.equals(saved);
        assert !new IntelCombatReport(faction,result).isValid() : "Simulation leaked to ordinary DCR lookup";
        assert SerializationManager.getAllSavedCombatResultsForAggregation().equals(List.of(campaign));
        var player=new FleetChoice("test/player","The Answer",List.of(fleet(true)),"");
        var manual=new Batch(enemy,10,30,true,true,ObjectiveLayout.RANDOM,player,true);
        manual.launch(dialog);
        manual.attached=true;
        checkReport(manual,true);
        String file=manual.report.output.path()+"DCR/001.tsv";
        String automatic=files.remove(file);
        assert automatic!=null;
        entries.get(2).buttonPressConfirmed("dcr_export_tsv",null);
        assert automatic.equals(files.get(file));
        assert manual.report.finish(1).startsWith("Open Report.html");
        String single=files.get(manual.report.output.path()+"Report.html");
        assert single.contains("Manual") && single.contains("Combat report") && !single.contains("Stopped");
        assert batch.report.finish(2).startsWith("Open Report.html");
        assert batch.report.output.location().startsWith("saves/common/Black Box/Reports/");
        assert files.keySet().stream().noneMatch(f->f.startsWith(denied));
        for (String part:List.of("DCR/001_part001.tsv","DCR/001_part002.tsv","DCR/002.tsv","Data/batch.tsv",
                "Data/fleets.tsv","Data/ships.tsv","Data/weapons.tsv","Data/runs.tsv","Report.html"))
            assert files.containsKey(batch.report.output.path()+part):part;
        assert manual.report.output.location().startsWith("mods/Black Box Exports/Reports/");
        String multi=files.get(batch.report.output.path()+"Report.html");
        assert multi.contains("Micromissile saturation") && multi.contains("63,000") && multi.contains("Stopped during fight 3 of 3");
        assert files.get(batch.report.output.path()+"Data/runs.tsv").contains("\tDCR/001_part001.tsv\tPlayer");
        assert label(entries.get(2)).matches("Manual / Third Strike Your side +The Answer Run 01/01.*");
        assert SerializationManager.getAllSavedCombatResultsForAggregation().equals(List.of(campaign));
        ui.setSelectedIntel(first);
        for (int i=1;i<=19;i++) {
            var next=new CombatResult("next"+i,"Test","Fleet",result.engagementEndTime+i,
                    new Damage[0],60,CombatGoal.BATTLE,List.of());
            SessionIntel.publish(faction,next,"Tri-Tachyon","Ordo",i,19,true,null);
        }
        assert entries.size()==20 && !entries.contains(first) && ui.getSelectedIntel()==null;
        var last=entries.get(19);
        assert last.getSortString().compareTo(first.getSortString())<0;
        assert label(last).matches("Ordo Your side +Tri-Tachyon Run 19/19.*");
        entries.add(ordinary);
        ui.setSelectedIntel(last);
        plugin.beforeGameSave();
        assert entries.equals(List.of(ordinary)) && ui.getSelectedIntel()==null;
        plugin.afterGameSave();
        assert entries.size()==21 && ui.getSelectedIntel()==last;
        ui.setSelectedIntel(ordinary);
        plugin.beforeGameSave();
        assert entries.equals(List.of(ordinary)) && ui.getSelectedIntel()==ordinary;
        plugin.onGameSaveFailed();
        assert entries.size()==21 && ui.getSelectedIntel()==ordinary;
        assert ordinary.isValid() && campaignSettings.equals(saved);
        assert SerializationManager.getAllSavedCombatResultsForAggregation().equals(List.of(campaign));
        entries.clear(); // A new campaign has its own Intel manager.
        plugin.onGameLoad(false);
        plugin.beforeGameSave();
        plugin.afterGameSave();
        assert entries.isEmpty();
        custody(plugin,entries,faction);
        BatchIntelTests.run(plugin,entries,batch,manual);
        var pd=new Batch(enemy,2,2,true,false,ObjectiveLayout.OFF,null,false);
        pd.launch(dialog);
        AggregateTests.fighterBreakdown(pd);
        HullTests.run(dialog);
        WriteFailureTests.split(dialog,micros,emp);
        System.out.println("Black Box Intel passed. DCR detail, both sides, history isolation, custody, notifications, save, save failure and reload.");
    }

    private static void checkSplitReport(Batch batch,BlackBoxIntel entry,CombatResult result,String micros,String emp) {
        String prefix=batch.report.output.path()+"DCR/001_part00";
        assert files.get(batch.report.output.path()+"Data/runs.tsv").contains("DCR/001_part001.tsv") : "Missing split report";
        String first=files.remove(prefix+"1.tsv"),second=files.remove(prefix+"2.tsv");
        assert first.endsWith("\r\n") && first.length()<=900000 && second.length()<=900000;
        String full=first+second;
        assert full.contains(micros) && full.endsWith(emp);
        assert full.equals(data.scripts.combatanalytics.ExportCheck.tsv(List.of(result)));
        entry.buttonPressConfirmed("dcr_export_tsv",null);
        assert first.equals(files.get(prefix+"1.tsv")) && second.equals(files.get(prefix+"2.tsv"));
    }

    private static void custody(BlackBox plugin,List<IntelInfoPlugin> entries,FactionAPI faction) {
        var reports=Global.getSector();
        var settings=Global.getSettings();
        var ui=reports.getIntel();
        var swap=new SwapTests();
        swap.install(false);
        var fleet=Global.getSector().getPlayerFleet();
        var notices=new ArrayList<IntelInfoPlugin>();
        boolean[] dialogOpen={true};
        var campaign=stub(CampaignUIAPI.class,(k,a)->switch(k) {
            case "isShowingDialog" -> dialogOpen[0];
            case "addMessage" -> {
                assert a[1]==MessageClickAction.INTEL_TAB && a[0]==a[2] && entries.contains(a[0]);
                notices.add((IntelInfoPlugin)a[0]);
                yield null;
            }
            default -> null;
        });
        Global.setSector(stub(SectorAPI.class,(k,a)->switch(k) {
            case "getPlayerFleet" -> fleet;
            case "getPlayerPerson" -> swap.player;
            case "getPlayerStats" -> swap.player.getStats();
            case "getPlayerFaction" -> faction;
            case "getPersistentData" -> swap.persist;
            case "getCampaignUI" -> campaign;
            case "getIntelManager" -> reports.getIntelManager();
            case "getIntel" -> ui;
            case "getClock" -> reports.getClock();
            case "getListenerManager" -> reports.getListenerManager();
            default -> null;
        }));
        try {
            var hotkey=new BlackBox.Hotkey();
            var template=List.of(AdversaryTests.roster());
            swap.fail=true;
            try { PlayerFleetSwap.replace("bad","Bad",template); throw new AssertionError(); }
            catch (IllegalStateException expected) { assert expected.getMessage().contains("simulate"); }
            assert entries.isEmpty();
            PlayerFleetSwap.replace("one","First",template);
            var notice=entries.get(0);
            assert notice instanceof FleetCustodyIntel && !notice.isNew() && !notice.isHidden();
            assert notice.getIntelTags(null).equals(Set.of("Black Box")) && notice.getMapLocation(null)==null;
            assert label(notice).contains("Original fleet in custody") && label(notice).contains("First");
            String details=label(notice,IntelInfoPlugin.ListInfoMode.IN_DESC);
            assert details.contains("1 ship ") && details.contains("1 officer ") && details.contains("12");
            assert details.contains("A\tB") && details.contains("Shift + F9") && details.contains("Restore original fleet and skills");
            assert details.contains("story points") && details.contains("before disabling Black Box");
            PlayerFleetSwap.replace("generated/hegemony/240","Hegemony / 238 DP",template);
            assert entries.equals(List.of(notice)) && label(notice).contains("Hegemony") && !label(notice).contains("238 DP");
            assert label(notice,IntelInfoPlugin.ListInfoMode.MESSAGES).contains("Black Box / Original fleet in custody");
            assert label(notice,IntelInfoPlugin.ListInfoMode.IN_DESC).equals(details);
            hotkey.processCampaignInputPreCore(List.of());
            assert notices.isEmpty();
            dialogOpen[0]=false;
            hotkey.processCampaignInputPreCore(List.of());
            assert notices.equals(List.of(notice));
            ui.setSelectedIntel(notice);
            notice.setPlayerVisibleTimestamp(13L);
            for (boolean failed:new boolean[]{false,true}) {
                plugin.beforeGameSave();
                assert ui.getSelectedIntel()==null && entries.isEmpty();
                if (failed) plugin.onGameSaveFailed();
                else plugin.afterGameSave();
                assert entries.equals(List.of(notice)) && ui.getSelectedIntel()==notice;
                assert notice.getPlayerVisibleTimestamp()==13L;
            }
            PlayerFleetSwap.replace("two","Second",template);
            hotkey.processCampaignInputPreCore(List.of());
            assert entries.equals(List.of(notice)) && notices.size()==1 && label(notice).contains("Second");
            plugin.beforeGameSave();
            plugin.onGameLoad(false);
            hotkey.processCampaignInputPreCore(List.of());
            assert notices.size()==1 && entries.size()==1 && entries.get(0)!=notice;
            var loaded=entries.get(0);
            assert label(loaded).contains("Second") && label(loaded,IntelInfoPlugin.ListInfoMode.IN_DESC).equals(details);
            for (int i=1;i<=21;i++) {
                var combat=new CombatResult("custody"+i,"Test","Fleet",i,new Damage[0],60,CombatGoal.BATTLE,List.of());
                SessionIntel.publish(faction,combat,"Second","Ordo",i,21,true,null);
            }
            assert entries.size()==21 && entries.contains(loaded);
            assert loaded.getSortTier().ordinal()<entries.get(1).getSortTier().ordinal();
            ui.setSelectedIntel(loaded);
            plugin.beforeGameSave();
            assert entries.isEmpty() && ui.getSelectedIntel()==null;
            plugin.afterGameSave();
            assert entries.size()==21 && ui.getSelectedIntel()==loaded;
            swap.fail=true;
            try { PlayerFleetSwap.restore(); throw new AssertionError(); }
            catch (IllegalStateException expected) { assert expected.getMessage().contains("simulate"); }
            assert entries.contains(loaded) && ui.getSelectedIntel()==loaded && PlayerFleetSwap.current().equals("Second");
            var screen=new PickerScreen();
            var buttons=new HashSet<Object>();
            var picker=picker(buttons,new HashSet<>(),new String[]{""},screen);
            assert buttons.contains("fleet/restore");
            picker.optionSelected("","fleet/restore");
            assert buttons.contains("fleet/undo") && "categories".equals(screen.escape);
            picker.optionSelected("","fleet/undo");
            assert screen.text().contains("Original fleet and skills restored.\n< You have been returned to your fleet/labour/dreams. Lucky you. >");
            assert screen.lines.stream().filter(s->s.startsWith("< ")).count()==1;
            assert !buttons.contains("fleet/restore");
            assert entries.size()==20 && !entries.contains(loaded) && ui.getSelectedIntel()==null;
            PlayerFleetSwap.replace("three","Third",template);
            PlayerFleetSwap.restore();
            hotkey.processCampaignInputPreCore(List.of());
            assert notices.size()==1 && entries.size()==20;
            swap.checkOriginal();
            entries.clear();
            plugin.onGameLoad(false);
            assert entries.isEmpty();
        } finally {
            Global.setSector(reports);
            Global.setSettings(settings);
        }
    }
}
