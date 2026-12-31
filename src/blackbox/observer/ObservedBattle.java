package blackbox.observer;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.combat.BattleCreationContext;
import com.fs.starfarer.api.fleet.FleetGoal;

/** A Black Box engagement takes precedence over the campaign's Admiral AI setting. */
public final class ObservedBattle extends BattleCreationContext {
    public final boolean manual, playerDeployAll;

    public ObservedBattle(CampaignFleetAPI player, CampaignFleetAPI opponent, boolean manual, boolean playerDeployAll) {
        super(player, FleetGoal.ATTACK, opponent, FleetGoal.ATTACK);
        this.manual = manual;
        this.playerDeployAll = playerDeployAll;
    }
}
