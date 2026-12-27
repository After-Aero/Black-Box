package fleettrials.observer;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.combat.BattleCreationContext;
import com.fs.starfarer.api.fleet.FleetGoal;

/** A single AI-controlled engagement. No campaign or LunaLib settings are changed. */
public final class ObservedBattle extends BattleCreationContext {
    public final boolean playerDeployAll;

    public ObservedBattle(CampaignFleetAPI player, CampaignFleetAPI opponent, boolean playerDeployAll) {
        super(player, FleetGoal.ATTACK, opponent, FleetGoal.ATTACK);
        this.playerDeployAll = playerDeployAll;
    }
}
