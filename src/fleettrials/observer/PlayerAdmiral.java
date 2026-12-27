package fleettrials.observer;

import com.fs.starfarer.api.combat.AdmiralAIPlugin;
import com.fs.starfarer.combat.CombatFleetManager;
import com.fs.starfarer.combat.ai.admiral.AdmiralAI;

final class PlayerAdmiral extends AdmiralAI {
    private final AdmiralAIPlugin alliedAdmiral;

    PlayerAdmiral(CombatFleetManager fleet, AdmiralAIPlugin alliedAdmiral) {
        super(fleet, false);
        this.alliedAdmiral = alliedAdmiral;
    }

    @Override
    public void preCombat() {
        super.preCombat();
        if (alliedAdmiral != null) {
            alliedAdmiral.preCombat();
        }
    }

    @Override
    public void advance(float amount) {
        super.advance(amount);
        if (alliedAdmiral != null) {
            alliedAdmiral.advance(amount);
        }
    }
}
