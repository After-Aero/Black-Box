package blackbox;

import blackbox.dcr.BlackBoxIntel;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.comm.CommMessageAPI.MessageClickAction;
import com.fs.starfarer.api.campaign.comm.IntelInfoPlugin;
import data.scripts.combatanalytics.data.CombatResult;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.List;

final class SessionIntel {
    private static final LinkedHashMap<BlackBoxIntel,BatchReport.Fight> recent=new LinkedHashMap<>();
    private static final ArrayDeque<BatchIntel> batches=new ArrayDeque<>();
    private static final BatchHistory history=new BatchHistory();
    private static FleetCustodyIntel custody;
    private static IntelInfoPlugin selected;
    private static boolean pending,detached;

    private SessionIntel() {}

    static void onLoad() {
        recent.clear();
        batches.clear();
        custody=null;
        selected=null;
        pending=detached=false;
        syncCustody(false);
        if (Global.getSector().getIntelManager()!=null) {
            var reports=history.recent();
            for (int i=reports.size()-1;i>=0;i--) addBatch(reports.get(i));
        }
    }

    static List<BatchReport> batches() { return history.recent(); }

    static BlackBoxIntel fight(BatchReport.Fight fight) {
        // Two runs can have identical results. Only the original row links to a live DCR entry.
        for (var entry:recent.entrySet()) if (entry.getValue()==fight) return entry.getKey();
        return null;
    }

    static String finish(Batch batch) {
        var report=batch.report.result();
        if (batch.count<=1) return "Open Intel (E) > Black Box to review the last 20 fights from this session.";
        if (report==null || report.played()==0 || report.played()!=batch.completed) return "Batch report unavailable in Intel. Your files are on disk.";
        boolean saved=history.remember(report);
        if (!addBatch(report)) return "Could not display this batch in Intel. Your files are on disk.";
        if (!saved) return "Open Intel (E) > Black Box to review this batch. The history file could not be updated.";
        return "Open Intel (E) > Black Box to review this batch or compare it with another.";
    }

    private static boolean addBatch(BatchReport report) {
        try {
            var manager=Global.getSector().getIntelManager();
            if (manager==null) return false;
            var entry=new BatchIntel(report);
            manager.addIntel(entry,true);
            batches.addLast(entry);
            if (batches.size()>BatchHistory.LIMIT) remove(batches.removeFirst());
            return true;
        } catch (RuntimeException | LinkageError error) {
            Global.getLogger(BlackBox.class).warn("Could not display a batch in Intel",error);
            return false;
        }
    }

    static void publish(FactionAPI faction,CombatResult combat,String player,String opponent,int number,int count,
                        boolean won,BatchReport.Fight fight) {
        var manager=Global.getSector().getIntelManager();
        if (manager==null) return;
        var entry=new BlackBoxIntel(faction,combat,player,opponent,number,count,won);
        if (!entry.isValid()) throw new IllegalStateException("DCR could not read fight "+combat.combatId);
        manager.addIntel(entry,true);
        recent.put(entry,fight);
        if (recent.size()>20) {
            var oldest=recent.keySet().iterator().next();
            recent.remove(oldest);
            remove(oldest);
        }
    }

    static void syncCustody(boolean notify) {
        try {
            var manager=Global.getSector().getIntelManager();
            if (manager==null) return;
            if (PlayerFleetSwap.current()==null) {
                pending=false;
                if (custody!=null) remove(custody);
                custody=null;
            } else if (custody==null) {
                var entry=new FleetCustodyIntel();
                manager.addIntel(entry,true);
                custody=entry;
                pending=notify;
            }
        } catch (RuntimeException | LinkageError error) {
            Global.getLogger(BlackBox.class).warn("Could not update fleet custody in Intel",error);
        }
    }

    // The picker covers the campaign feed. Wait for the map, even if several swaps happen first.
    static void showPendingNotice() {
        if (!pending) return;
        var ui=Global.getSector().getCampaignUI();
        if (ui.isShowingDialog() || ui.isShowingMenu() || ui.getCurrentCoreTab()!=null) return;
        pending=false;
        try {
            ui.addMessage(custody,MessageClickAction.INTEL_TAB,custody);
        } catch (RuntimeException | LinkageError error) {
            Global.getLogger(BlackBox.class).warn("Could not display the fleet custody notice",error);
        }
    }

    private static void remove(IntelInfoPlugin entry) {
        var sector=Global.getSector();
        if (sector.getIntel().getSelectedIntel()==entry) sector.getIntel().setSelectedIntel(null);
        sector.getIntelManager().removeIntel(entry);
    }

    // Neither the Intel list nor its separate selection may put mod classes into the save.
    static void beforeSave() {
        if (detached || recent.isEmpty() && batches.isEmpty() && custody==null) return;
        detached=true;
        var current=Global.getSector().getIntel().getSelectedIntel();
        if (current==custody || recent.containsKey(current) || batches.contains(current)) selected=current;
        if (custody!=null) remove(custody);
        for (var entry:batches) remove(entry);
        for (var entry:recent.keySet()) remove(entry);
    }

    static void afterSave() {
        if (!detached) return;
        detached=false;
        if (custody!=null) reattach(custody);
        for (var entry:batches) reattach(entry);
        for (var entry:recent.keySet()) reattach(entry);
        if (selected!=null) {
            Global.getSector().getIntel().setSelectedIntel(selected);
            selected=null;
        }
    }

    private static void reattach(IntelInfoPlugin entry) {
        Long timestamp=entry.getPlayerVisibleTimestamp();
        Global.getSector().getIntelManager().addIntel(entry,true);
        entry.setPlayerVisibleTimestamp(timestamp);
    }
}
