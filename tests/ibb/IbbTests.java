package blackbox;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import data.scripts.SWPModPlugin;
import data.scripts.campaign.intel.SWP_IBBIntel;
import java.util.*;
import static blackbox.Tests.*;

public class IbbTests {
    public static void main(String[] args) throws Exception {
        var player=fleet(true);
        setup(player,Set.of("swp","diableavionics",Tania.MOD));
        var site=new PreviewSystem();
        var defenders=fleet(true);
        site.addEntity(defenders);
        site.addEntity(defenders);
        assert site.fleet()==defenders;
        try { site.addEntity(fleet(true)); throw new AssertionError("Accepted two different fleets"); }
        catch (IllegalStateException expected) { assert site.fleet()==defenders; }
        var category=Opponents.Category.IBB;
        var buttons=new LinkedHashSet<Object>();
        var directEscape=new HashSet<Object>();
        SWPModPlugin.diableExists=true;
        SWPModPlugin.Module_FamousBounties=false;
        var ui=picker(buttons,directEscape);
        assert !buttons.contains(category) && Opponents.find(category,"").isEmpty();
        assert !buttons.contains(Opponents.Category.TANIA) && buttons.contains("more");
        ui.optionSelected("","more");
        assert buttons.equals(Set.of(Opponents.Category.TANIA,"categories"));
        ui.optionSelected("","categories");
        assert buttons.contains("generate") && buttons.size()==8 && directEscape.isEmpty();
        SWPModPlugin.Module_FamousBounties=true;
        ui.optionSelected("","categories");
        assert buttons.contains("more") && !buttons.contains(category);
        ui.optionSelected("","more");
        assert buttons.contains(category):buttons;
        assert buttons.contains(Opponents.Category.TANIA) && !buttons.contains(Opponents.Category.KOL);
        ui.optionSelected("","categories");
        ui.optionSelected("",Opponents.Category.BOUNTIES);
        assert buttons.contains("categories");
        ui.optionSelected("","categories");
        assert buttons.size()==8 && directEscape.isEmpty();
        ui.optionSelected("","more");
        ui.optionSelected("",category);
        assert buttons.contains("more");
        assert buttons.contains("job/ibb/gulf") && !buttons.contains("job/ibb/yamato");
        assert Opponents.find(category,"CAPTAIN").size()==3;
        assert Opponents.find(category,"undine").equals(List.of("ibb/undine"));
        ui.optionSelected("","job/ibb/gulf");
        assert buttons.contains("fleet/simulate") && buttons.contains("fleet/again") && SWP_IBBIntel.rolls==1;
        ui.optionSelected("","fleet/confirm");
        ui.optionSelected("","fleet/view");
        ui.optionSelected("","fleet/battle");
        assert buttons.contains("start") && buttons.contains("reroll") && SWP_IBBIntel.rolls==1;
        ui.optionSelected("","reroll");
        ui.optionSelected("","start");
        var first=BlackBox.batch;
        assert first.reroll && SWP_IBBIntel.rolls==1;
        first.stopped="Interrupted";
        ui.backFromEngagement(null);
        ui.optionSelected("","back");
        ui.optionSelected("","fleet/view");
        ui.optionSelected("","fleet/again");
        assert buttons.contains("fleet/battle") && SWP_IBBIntel.rolls==2;
        ui.optionSelected("","fleet/simulate");
        assert buttons.contains("fleet/clear") && buttons.size()==9 && directEscape.isEmpty();
        campaignSettings.put("aero_black_box_original_v1",Map.of("label","Test fleet"));
        ui.optionSelected("","categories");
        assert List.copyOf(buttons).subList(6,buttons.size()).equals(List.of("fleet/clear","fleet/restore","export/open","exit"));
        assert directEscape.equals(Set.of("exit"));
        campaignSettings.remove("aero_black_box_original_v1");

        var side=FleetChoice.prepare("ibb/gulf");
        var copy=side.fleets().get(0);
        var source=SWP_IBBIntel.last;
        assert copy!=source && copy.getCommander()!=source.getCommander();
        assert copy.getFlagship().getCaptain()==copy.getCommander();
        assert copy.getFlagship().getVariant().getHullVariantId().equals("Gulf");
        var escort=copy.getFleetData().getMembersListCopy().get(1);
        assert escort.getCaptain()!=null && escort.getCaptain()!=source.getFleetData().getMembersListCopy().get(1).getCaptain();
        var dialog=stub(InteractionDialogAPI.class,(k,a)->null);
        for (boolean reroll:List.of(false,true)) {
            int rolls=SWP_IBBIntel.rolls;
            var batch=new Batch(FleetChoice.prepare("ibb/undine"),20,2,false,reroll,ObjectiveLayout.RANDOM,side,false);
            for (int i=0;i<20;i++) {
                batch.completed=i;
                batch.launch(dialog);
                assert batch.context.enemyDeployAll && batch.context.objectivesAllowed;
                var enemy=batch.context.getOtherFleet();
                assert enemy!=batch.opponent.get(0) && enemy.getFleetData().getMembersListCopy().size()==2;
                enemy.getFleetData().removeFleetMember(enemy.getFlagship());
            }
            assert SWP_IBBIntel.rolls==rolls+(reroll?20:1);
        }
        try {
            Opponents.snapshot("ibb/broken");
            throw new AssertionError("Expected missing fleet");
        } catch (IllegalStateException expected) { assert expected.getMessage().contains("ibb/broken"); }
        assert Opponents.find(category,"").equals(List.of("ibb/undine","ibb/gulf"));
        SWPModPlugin.Module_FamousBounties=false;
        ui.optionSelected("","categories");
        assert !buttons.contains(category) && Opponents.find(category,"").isEmpty();
        assert !buttons.contains(Opponents.Category.TANIA) && buttons.contains("more");
        ui.optionSelected("","more");
        assert buttons.equals(Set.of(Opponents.Category.TANIA,"categories"));
        ui.optionSelected("","categories");
        assert campaignSettings.isEmpty();
        System.out.println("IBB toggle, factions, copy, fixed and regenerated batches, and failed fleet isolation passed.");
    }
}
