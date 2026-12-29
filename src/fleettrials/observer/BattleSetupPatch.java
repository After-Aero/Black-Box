package fleettrials.observer;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.AdmiralAIPlugin;
import com.fs.starfarer.combat.CombatEngine;
import com.fs.starfarer.combat.CombatFleetManager;
import com.fs.starfarer.combat.ai.admiral.AdmiralAI;
import patchlib.api.context.AfterContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.After;
import patchlib.api.patch.Patch;

@Patch(target = @ClassMatch(type = CombatEngine.class))
public final class BattleSetupPatch {
    @After(target = @MethodMatch(methodName = "preCombat", parameterCount = 0))
    public static void attachPlayerAdmiral(AfterContext context) {
        CombatEngine engine = context.getInferredSelf();
        if (engine.isUsingDummyFleets() || !FleetObserver.shouldObserve(engine)) return;

        CombatFleetManager playerFleet = engine.getPlayerFleetManager();
        if (playerFleet == null || engine.getEnemyFleetManager() == null
                || engine.getCustomData().containsKey(FleetObserver.ACTIVE_ADMIRAL)) {
            return;
        }

        AdmiralAIPlugin admiral = playerFleet.getAdmiralAI();
        if (admiral instanceof AdmiralAI vanilla && vanilla.isAllyMode()) {
            // The allies still need their own orders when the AI takes over the player's ships.
            admiral = new PlayerAdmiral(playerFleet, vanilla);
        } else if (!(admiral instanceof AdmiralAI)) {
            admiral = new AdmiralAI(playerFleet, false);
        }

        playerFleet.setAdmiralAI(admiral);
        engine.getCustomData().put(FleetObserver.ACTIVE_ADMIRAL, admiral);
        boolean deployAll = FleetObserver.deployAllFor(engine.getContext());
        if (deployAll) {
            engine.getCustomData().put(FleetObserver.DEPLOY_ALL_ADMIRAL, admiral);
        }
        Global.getLogger(BattleSetupPatch.class).info("The Trials admiral active for this battle, Deploy All = " + deployAll);
    }
}
