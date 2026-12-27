package fleettrials;

import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.combat.listeners.*;
import org.lwjgl.util.vector.Vector2f;

// The regular jump listener looks up a campaign BattleAPI. A trial never creates one.
// Match the lethal-hit interception and half-second exit on The Answer's copied ships.
final class AnswerJump implements HullDamageAboutToBeTakenListener {
    private boolean leaving;
    private float remaining=0.5f;

    static void attach(ShipAPI ship,boolean player,boolean enemy) {
        if (ship==null || !(ship.getOriginalOwner()==0 && player || ship.getOriginalOwner()==1 && enemy) || ship.isFighter() || ship.isStation()
                || ship.isStationModule() || ship.getFleetMember()==null || ship.hasListenerOfClass(AnswerJump.class)) return;
        ship.addListener(new AnswerJump());
    }

    @Override public boolean notifyAboutToTakeHullDamage(Object source,ShipAPI ship,Vector2f point,float damage) {
        if (leaving) return true;
        if (damage<ship.getHitpoints()) return false;
        leaving=true;
        ship.setHitpoints(1f);
        if (ship.getShield()!=null && ship.getShield().isOn()) ship.getShield().toggleOff();
        ship.setApplyExtraAlphaToEngines(true);
        ship.addListener((AdvanceableListener) amount->{
            ship.setRetreating(true,false);
            ship.setPhased(true);
            ship.setHoldFireOneFrame(true);
            ship.blockCommandForOneFrame(ShipCommand.USE_SYSTEM);
            ship.blockCommandForOneFrame(ShipCommand.TOGGLE_SHIELD_OR_PHASE_CLOAK);
            remaining=Math.max(0,remaining-amount);
            ship.setExtraAlphaMult2(remaining*2);
            if (remaining==0) ship.getLocation().set(0f,1000000f);
        });
        return true;
    }
}
