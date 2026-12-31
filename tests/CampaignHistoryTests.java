package blackbox;

import com.fs.starfarer.api.campaign.CampaignUIAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.InteractionDialogPlugin;
import patchlib.api.context.MethodCallContext;
import static blackbox.Tests.stub;

final class CampaignHistoryTests {
    private long timestamp;
    private boolean won;
    private int writes;

    private MethodCallContext setter(CampaignUIAPI ui,Runnable write) {
        return stub(MethodCallContext.class,(method,args)->{
            if (method.equals("getInferredSelf")) return ui;
            if (method.equals("call")) {
                writes++;
                write.run();
            }
            return null;
        });
    }

    private void returned(InteractionDialogPlugin plugin,long time,boolean victory) {
        var dialog=stub(InteractionDialogAPI.class,(k,a)->k.equals("getPlugin")?plugin:null);
        var ui=stub(CampaignUIAPI.class,(k,a)->k.equals("getCurrentInteractionDialog")?dialog:null);
        CampaignHistoryPatch.recordTime(setter(ui,()->timestamp=time));
        CampaignHistoryPatch.recordOutcome(setter(ui,()->won=victory));
    }

    static void run() {
        var history=new CampaignHistoryTests();
        var campaign=stub(InteractionDialogPlugin.class,(k,a)->null);
        var simulation=new BlackBoxDialog();
        assert BlackBox.batch==null;
        history.returned(campaign,10,false);
        history.returned(simulation,20,true);
        history.returned(simulation,30,true); // Black Box ends an interrupted fight with a player win.
        assert history.writes==2 && history.timestamp==10 && !history.won;
        history.returned(campaign,40,true);
        history.returned(simulation,50,false);
        assert history.writes==4 && history.timestamp==40 && history.won;
        history.returned(campaign,50,false);
        assert history.writes==6 && history.timestamp==50 && !history.won;
    }
}
