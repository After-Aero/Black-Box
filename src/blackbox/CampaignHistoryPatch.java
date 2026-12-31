package blackbox;

import com.fs.starfarer.api.campaign.CampaignUIAPI;
import com.fs.starfarer.campaign.CampaignEngine;
import com.fs.starfarer.campaign.CampaignState;
import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectMethodCall;

@Patch(target=@ClassMatch(type=CampaignState.class))
public final class CampaignHistoryPatch {
    // RC10 writes both values after backFromEngagement has cleared BlackBox.batch.
    // The dialog that received the result is still open, even on an interrupted fight.
    private static void recordCampaignBattle(MethodCallContext call) {
        CampaignUIAPI ui=call.getInferredSelf();
        var dialog=ui.getCurrentInteractionDialog();
        if (dialog==null || !(dialog.getPlugin() instanceof BlackBoxDialog)) call.call();
    }

    @RedirectMethodCall(target=@MethodMatch(methodName="prepare",parameterCount=0),
            owner=@ClassMatch(type=CampaignEngine.class),
            call=@MethodMatch(methodName="setLastPlayerBattleTimestamp",parameterTypes=long.class))
    public static void recordTime(MethodCallContext call) {
        recordCampaignBattle(call);
    }

    @RedirectMethodCall(target=@MethodMatch(methodName="prepare",parameterCount=0),
            owner=@ClassMatch(type=CampaignEngine.class),
            call=@MethodMatch(methodName="setLastPlayerBattleWon",parameterTypes=boolean.class))
    public static void recordOutcome(MethodCallContext call) {
        recordCampaignBattle(call);
    }
}
