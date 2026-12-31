package blackbox;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.combat.*;
import data.scripts.combatanalytics.damagedetection.*;
import java.util.*;

import static blackbox.Tests.*;

final class CollectorTests {
    static void run(InteractionDialogAPI dialog) throws Exception {
        var enemy=new FleetChoice("test","Collector",List.of(fleet(true)),"");
        var old=Global.getCombatEngine();
        try {
            for (boolean first:List.of(true,false)) {
                var b=new Batch(enemy,3,2,true,false,ObjectiveLayout.RANDOM,null,false);
                BlackBox.batch=b;
                if (!first) {
                    fight(b,dialog,false);
                    assert b.completed==1 && b.stopped==null && b.report.result().totals[0].shipDamage()==0;
                }
                fight(b,dialog,true);
                assert b.stopped.contains("DCR") && b.completed==(first?0:1);
                assert b.report.result().played()==b.completed;
                assert !files.containsKey(b.report.output.path()+"DCR/"+Reports.number(b.completed+1)+".tsv");
                if (!first) {
                    String runs=files.get(b.report.output.path()+"Data/runs.tsv");
                    assert runs.contains(b.stopped) && runs.lines().count()==4;
                }
            }
        } finally {
            BlackBox.batch=null;
            Global.setCombatEngine(old);
        }
        System.out.println("DCR cutoff excluded on first and later fights. Zero damage with a healthy collector counted.");
    }

    private static void fight(Batch b,InteractionDialogAPI dialog,boolean fail) throws Exception {
        b.launch(dialog);
        b.attached=true;
        var engine=stub(CombatEngineAPI.class,(k,a)->switch(k) {
            case "getTotalElapsedTime" -> 45f;
            case "getElapsedInLastFrame" -> .025f;
            case "getCustomData" -> new HashMap<>();
            case "getContext" -> b.context;
            default -> null;
        });
        Global.setCombatEngine(engine);
        DamageDetector.init(engine);
        DamageDetector.advance(.025f);
        assert DamageCollector.isActive();
        if (fail) for (int i=0;i<50;i++) DamageCollector.hookFailed("test",new IllegalStateException("Injected failure"));
        assert DamageCollector.isRunning() && DamageCollector.isActive()!=fail;
        var left=b.context.getPlayerFleet().getFlagship();
        var right=b.context.getOtherFleet().getFlagship();
        var win=stub(EngagementResultForFleetAPI.class,(k,a)->k.equals("getDeployed")?List.of(left):null);
        var lose=stub(EngagementResultForFleetAPI.class,(k,a)->k.equals("getDestroyed")?List.of(right):null);
        b.returned(stub(EngagementResultAPI.class,(k,a)->switch(k) {
            case "didPlayerWin" -> true;
            case "getWinnerResult" -> win;
            case "getLoserResult" -> lose;
            default -> null;
        }));
        assert !DamageCollector.isRunning();
    }
}
