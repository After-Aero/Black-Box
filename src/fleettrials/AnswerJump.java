package fleettrials;

import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.combat.listeners.*;
import org.lwjgl.util.vector.Vector2f;

// The campaign version of the jump also handles the escorts' withdrawal from the sector.
final class AnswerJump implements HullDamageAboutToBeTakenListener {
    private static final float JUMP_TIME=0.5f;
    private boolean leaving;
    private float remaining=JUMP_TIME;

    static boolean applies(String id) {
        return "diable_signal_lost".equals(id) || Bounties.GULF_II.equals(id);
    }

    static void attach(ShipAPI ship,boolean player,boolean enemy) {
        if (ship==null) return;
        int side=ship.getOriginalOwner();
        if (!(side==0 && player || side==1 && enemy)) return;
        if (ship.isFighter() || ship.isStation() || ship.isStationModule()
                || ship.getFleetMember()==null || ship.hasListenerOfClass(AnswerJump.class)) return;
        ship.addListener(new AnswerJump());
    }

    @Override public boolean notifyAboutToTakeHullDamage(Object source,ShipAPI ship,Vector2f point,float damage) {
        if (leaving) return true;
        if (damage<ship.getHitpoints()) return false;
        // Keep the last hull point until the ship jumps out.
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
            ship.setExtraAlphaMult2(remaining/JUMP_TIME);
            if (remaining==0) ship.getLocation().set(0f,ship.getOriginalOwner()==0?-1000000f:1000000f);
        });
        return true;
    }
}
