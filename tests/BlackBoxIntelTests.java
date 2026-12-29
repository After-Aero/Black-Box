package blackbox;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.comm.IntelInfoPlugin;
import com.fs.starfarer.api.campaign.comm.IntelManagerAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import data.scripts.combatanalytics.IntelCombatReport;
import data.scripts.combatanalytics.SerializationManager;
import data.scripts.combatanalytics.data.*;
import blackbox.dcr.BlackBoxIntel;
import java.util.*;
import static blackbox.Tests.*;

/** Runs with the actual PatchLib agent and DCR jar, in a disposable sector. */
public final class BlackBoxIntelTests {
    private static String label(IntelInfoPlugin entry) {
        var text=new StringBuilder();
        entry.createIntelInfo(stub(TooltipMakerAPI.class,(k,a)->{
            if (k.equals("addPara")) {
                text.append(a.length==2?a[0]:String.format((String)a[0],(Object[])a[3])).append(' ');
            }
            return null;
        }),IntelInfoPlugin.ListInfoMode.INTEL);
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
            case "getClock" -> stub(CampaignClockAPI.class,(s,x)->null);
            case "getListenerManager" -> listeners;
            case "getPersistentData" -> campaignSettings;
            default -> null;
        }));
        var plugin=new BlackBox();
        plugin.onGameLoad(false);
        var faction=original.getFaction();
        var campaign=new CombatResult("campaign","Test","Patrol",1234,new Damage[0],60,CombatGoal.BATTLE,List.of());
        SerializationManager.saveCombatResult(campaign);
        var ordinary=new IntelCombatReport(faction,campaign);
        assert ordinary.isValid() && !campaignSettings.isEmpty();
        var saved=Map.copyOf(campaignSettings);
        var batch=new Batch("test",3,2,true,false,ObjectiveLayout.RANDOM,original,List.of(fleet(true)),"Third Strike");
        var dialog=stub(InteractionDialogAPI.class,(s,x)->null);
        for (int i=0;i<3;i++) {
            batch.launch(dialog);
            batch.attached=true;
            if (i<2) checkReport(batch,i==0);
            else {
                batch.stopped="Cancelled";
                batch.exportResult(null,null);
            }
        }
        assert entries.size()==2 : entries;
        var first=(BlackBoxIntel)entries.get(0);
        assert first.getIntelTags(null).equals(Set.of("Black Box"));
        assert first.isValid() && !first.isNew() && !first.shouldRemoveIntel();
        assert label(first).matches("Third Strike Run 01/03 +Victory +1:00 ") : label(first);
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
        assert campaignSettings.equals(saved);
        assert !new IntelCombatReport(faction,result).isValid() : "Simulation leaked to ordinary DCR lookup";
        assert SerializationManager.getAllSavedCombatResultsForAggregation().equals(List.of(campaign));
        ui.setSelectedIntel(first);
        for (int i=1;i<=19;i++) {
            var next=new CombatResult("next"+i,"Test","Fleet",result.engagementEndTime+i,
                    new Damage[0],60,CombatGoal.BATTLE,List.of());
            BlackBoxIntel.publish(faction,next,"Ordo",i,19,true);
        }
        assert entries.size()==20 && !entries.contains(first) && ui.getSelectedIntel()==null;
        var last=entries.get(19);
        assert last.getSortString().compareTo(first.getSortString())<0;
        assert label(last).contains("Ordo Run 19/19");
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
        System.out.println("Black Box Intel passed. DCR detail, history isolation, tags, cancellation, 20 reports, save, save failure and reload.");
    }
}
