package fleettrials.observer;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.CombatFleetManagerAPI;
import com.fs.starfarer.api.mission.FleetSide;
import com.fs.starfarer.combat.CombatState;
import com.fs.starfarer.combat.entities.Ship;
import patchlib.api.context.AfterContext;
import patchlib.api.context.BeforeContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.After;
import patchlib.api.patch.Before;
import patchlib.api.patch.Patch;

@Patch(target = @ClassMatch(type = CombatState.class))
public final class CombatObserverPatch {
    @Before(target = @MethodMatch(methodName = "showDeployDialog", parameterCount = 0))
    public static void skipDeploymentDialog(BeforeContext context) {
        if (isObserving()) {
            // Battle startup opens the command map immediately before the deployment dialog.
            CombatState state = context.getInferredSelf();
            state.hideWarroom();
            context.skipOriginal(null);
        }
    }

    @After(target = @MethodMatch(methodName = "setPlayerShip", parameterTypes = {Ship.class}))
    public static void enableShipAutopilot(AfterContext context) {
        if (isObserving()) {
            Ship ship = (Ship) context.getArg(0);
            if (ship != null && !ship.isShuttlePod()) {
                CombatState state = context.getInferredSelf();
                if (!state.isAutopilotOn() || ship.getShipAI() == null) {
                    state.setAutopilot(true);
                }
            }
        }
    }

    @Before(target = @MethodMatch(methodName = "setAutopilot", parameterTypes = {boolean.class}))
    public static void keepShipAutopilot(BeforeContext context) {
        if (Boolean.FALSE.equals(context.getArg(0)) && isObserving()) {
            context.skipOriginal(null);
        }
    }

    @Before(target = @MethodMatch(methodName = "controlPlayerShip", parameterCount = 2))
    public static void skipDirectShipControls(BeforeContext context) {
        if (isObserving()) {
            context.skipOriginal(null);
        }
    }

    private static boolean isObserving() {
        CombatEngineAPI engine = Global.getCombatEngine();
        if (engine == null) {
            return false;
        }
        Object admiral = engine.getCustomData().get(FleetObserver.ACTIVE_ADMIRAL);
        if (admiral == null) {
            return false;
        }
        CombatFleetManagerAPI fleet = engine.getFleetManager(FleetSide.PLAYER);
        return fleet != null && fleet.getAdmiralAI() == admiral;
    }
}
