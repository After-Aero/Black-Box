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
    private float sample;
    private int frames;

    @Override public void init(CombatEngineAPI e) {
        engine=e;
        batch=null;
        sample=0;
        frames=0;
    }
    private boolean active() {
        var current=BlackBox.batch;
        if (current==null || engine==null || current.context==null || current.context!=engine.getContext()) return false;
        batch=current;
        return true;
    }

    @Override public void advance(float amount,List<InputEventAPI> events) {
        if (!active() || batch.stopped!=null || engine.isCombatOver()) return;
        try {
            if (!batch.manual && !observerReady()) return;
            if (!batch.attached) {
                var points=engine.getObjectives();
                StringJoiner objectives=new StringJoiner(" | ");
                for (var o:points) objectives.add(o.getType()+" "+Math.round(o.getLocation().x)+","+Math.round(o.getLocation().y));
                batch.layout=objectives.toString();
                if (batch.objectives.fixed() && !batch.objectives.matches(points)) {
                    batch.stop(engine,"The encounter changed the selected objective layout");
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
            if (batch.stopped!=null || engine.isPaused()) return;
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
            batch.stop(engine,"Combat controller failed");
        }
    }

    private boolean observerReady() {
        var data=engine.getCustomData();
        Object ai=data.get(FleetObserver.ACTIVE_ADMIRAL);
        if (ai==null || ai!=engine.getFleetManager(FleetSide.PLAYER).getAdmiralAI()) {
            if (++frames>90) batch.stop(engine,"Observer failed to attach");
            return false;
        }
        if (!batch.attached && batch.deploy != (data.get(FleetObserver.DEPLOY_ALL_ADMIRAL)==ai)) {
            batch.stop(engine,"Observer deployment setting mismatch");
            return false;
        }
        return true;
    }

    private void advanceClock() {
        if (engine.isPaused() && !engine.isUIShowingDialog()) engine.setPaused(false);
        if (engine.getTotalElapsedTime(false)>2700f) {
            batch.stop(engine,"Timeout after 45 minutes of combat");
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
