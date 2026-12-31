package blackbox;

import com.fs.starfarer.api.Global;
import blackbox.observer.FleetObserver;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.combat.listeners.FleetMemberDeploymentListener;
import com.fs.starfarer.api.mission.FleetSide;
import java.util.*;

public final class BlackBoxCombat extends BaseEveryFrameCombatPlugin {
    private static final String CLOCK="black_box_speed";
    private CombatEngineAPI engine;
    private Batch batch;
    private boolean ending;
    private float sample;
    private int frames;

    @Override public void init(CombatEngineAPI e) {
        engine=e;
        batch=null;
        ending=false;
        sample=0;
        frames=0;
    }
    private boolean active() {
        var current=BlackBox.batch;
        if (current==null || engine==null || current.context==null || current.context!=engine.getContext()) return false;
        batch=current;
        return true;
    }

    @Override public void processInputPreCoreControls(float amount,List<InputEventAPI> events) {
        if (!active() || ending || events==null) return;
        for (var event:events) if (BlackBox.shortcut(event)) {
            event.consume();
            stop("Interrupted");
            return;
        }
    }
    private void stop(String reason) {
        ending=true;
        batch.stopped=reason;
        engine.setPaused(false);
        // RC10 needs a winner even on Shift+F9. The interrupted run won't count.
        engine.endCombat(0.2f,FleetSide.PLAYER);
    }
    @Override public void advance(float amount,List<InputEventAPI> events) {
        if (!active() || ending || engine.isCombatOver()) return;
        try {
            if (!batch.manual && !observerReady()) return;
            if (!batch.attached) {
                var points=engine.getObjectives();
                StringJoiner objectives=new StringJoiner(" | ");
                for (var o:points) objectives.add(o.getType()+" "+Math.round(o.getLocation().x)+","+Math.round(o.getLocation().y));
                batch.layout=objectives.toString();
                if (batch.objectives.fixed() && !batch.objectives.matches(points)) {
                    stop("The encounter changed the selected objective layout");
                    return;
                }
                batch.attached=true;
                boolean playerJump=AnswerJump.applies(batch.playerId);
                boolean enemyJump=AnswerJump.applies(batch.id);
                if (playerJump || enemyJump) {
                    engine.getListenerManager().addListener((FleetMemberDeploymentListener) member->
                            AnswerJump.attach(member.getShip(),playerJump,enemyJump));
                    for (var ship:engine.getShips()) AnswerJump.attach(ship,playerJump,enemyJump);
                }
                Global.getLogger(BlackBoxCombat.class).info(batch.manual?"Manual combat":"Observer attached. Player Deploy All = "+batch.deploy+
                        ", enemy Deploy All = "+batch.context.enemyDeployAll);
            }
            if (!batch.manual) advanceClock();
            if (ending || engine.isPaused()) return;
            sample+=amount;
            if (sample<0.25f) return;
            for (var ship:engine.getShips()) {
                if (!ship.isAlive() || ship.isFighter() || ship.isStationModule() || ship.isShuttlePod()) continue;
                var member=ship.getFleetMember();
                if (member!=null) batch.deployed.merge(member.getId(),(double)sample,Double::sum);
            }
            sample=0;
        } catch (RuntimeException e) {
            Global.getLogger(BlackBoxCombat.class).error("Black Box controller failed",e);
            stop("Combat controller failed");
        }
    }

    private boolean observerReady() {
        var data=engine.getCustomData();
        Object ai=data.get(FleetObserver.ACTIVE_ADMIRAL);
        if (ai==null || ai!=engine.getFleetManager(FleetSide.PLAYER).getAdmiralAI()) {
            if (++frames>90) stop("Observer failed to attach");
            return false;
        }
        if (!batch.attached && batch.deploy != (data.get(FleetObserver.DEPLOY_ALL_ADMIRAL)==ai)) {
            stop("Observer deployment setting mismatch");
            return false;
        }
        return true;
    }

    private void advanceClock() {
        if (engine.isPaused() && !engine.isUIShowingDialog()) engine.setPaused(false);
        if (engine.getTotalElapsedTime(false)>2700f) {
            stop("Timeout after 45 minutes of combat");
            return;
        }
        // Otherwise SpeedUp stacks with the batch speed.
        float speedUp=1;
        var clock=engine.getTimeMult();
        for (var entry:clock.getMultMods().entrySet())
            if (entry.getKey().startsWith("SU_SpeedUpEveryFrame")) speedUp*=entry.getValue().value;
        if (speedUp>0) clock.modifyMult(CLOCK,1f/speedUp);
    }
}
