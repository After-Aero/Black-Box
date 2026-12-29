package fleettrials;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.SettingsAPI;
import com.fs.starfarer.api.combat.BattleCreationContext;
import com.fs.starfarer.api.combat.ShipHullSpecAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetGoal;
import java.nio.file.*;
import java.util.*;
import static fleettrials.Tests.*;

public class KolTests {
    private static ShipVariantAPI fit(Set<String> tags) {
        return stub(ShipVariantAPI.class,(k,a)->switch(k) {
            case "getHullSpec" -> stub(ShipHullSpecAPI.class,(s,x)->s.equals("getHullId")?"test_hull":null);
            case "clone" -> fit(new HashSet<>(tags));
            case "addTag" -> tags.add((String)a[0]);
            case "hasTag" -> tags.contains(a[0]);
            default -> null;
        });
    }

    public static void main(String[] args) throws Exception {
        var player=fleet(true);
        var category=Opponents.Category.KOL;
        var buttons=new HashSet<Object>();
        setup(player);
        picker(buttons);
        assert !buttons.contains(category) && Opponents.find(category,"").isEmpty();
        assert Opponents.find(Opponents.Category.PATROLS,"crusading").equals(List.of("patrol/knights"));

        var mods=new HashSet<>(Set.of(Kol.MOD));
        setup(player,mods);
        var settings=Global.getSettings();
        var missing=new HashSet<String>();
        Global.setSettings(stub(SettingsAPI.class,(k,a)->switch(k) {
            case "getModManager" -> settings.getModManager();
            case "getVariant" -> missing.contains(a[0])?null:fit(Set.of());
            case "getBattleSize" -> 400;
            default -> null;
        }));
        var ui=picker(buttons);
        assert buttons.contains(category) && !buttons.contains("more");
        mods.add(Tania.MOD);
        ui.optionSelected("","categories");
        assert buttons.contains("more") && !buttons.contains(category);
        ui.optionSelected("","more");
        assert buttons.contains(category) && buttons.contains(Opponents.Category.TANIA);
        mods.remove(Tania.MOD);
        ui.optionSelected("","categories");
        ui.optionSelected("",category);
        assert buttons.contains("categories");
        var keys=Opponents.find(category,"");
        assert keys.size()==19:keys;
        var pages=new ArrayList<String>();
        for (;;) {
            for (String id:keys) if (buttons.contains("job/"+id)) pages.add(id);
            if (!buttons.contains("next")) break;
            ui.optionSelected("","next");
            assert pages.size()<=keys.size();
        }
        assert pages.equals(keys);
        assert Opponents.find(category,"boss").size()==9;
        assert Opponents.find(category,"heavy patrol").size()==3;
        assert Opponents.find(category,"knights expedition").size()==4;
        assert Opponents.find(category,"invictus").equals(List.of("kol/hammer"));
        assert Opponents.find(category,"black site").equals(List.of("kol/nineveh"));
        var variants=Path.of(args[0],"data/variants");
        int checked=0;
        for (String id:keys) {
            var entry=Kol.encounter(id);
            assert entry.preset.id().equals(id);
            if (entry.variant!=null && Files.isDirectory(variants)) {
                assert Files.isRegularFile(variants.resolve(entry.variant+".variant")):entry.variant;
                checked++;
            }
            boolean tri=id.startsWith("kol/nin");
            boolean boss=tri || Set.of("kol/nian","kol/yukionna","kol/amaterasu","kol/heart").contains(id);
            boolean patrol=Set.of("kol/dawn","kol/dawn_heavy","kol/dusk","kol/dusk_heavy","kol/elysian","kol/elysian_heavy").contains(id);
            var source=fleet(false);
            var stock=fit(Set.of());
            source.getFleetData().addFleetMember(member(stock,source.getCommander()));
            source.getFleetData().addFleetMember(member(stock,person()));
            var template=entry.extract(source);
            assert !stock.hasTag("$zea_boss");
            for (int side:List.of(0,1)) {
                var copy=Fleets.copy(template,side);
                assert copy.getFlagship().getCaptain()==copy.getCommander();
                assert copy.getFlagship().getVariant().hasTag("$zea_boss")==boss:id;
                assert !copy.getFleetData().getMembersListCopy().get(1).getVariant().hasTag("$zea_boss");
                copy.getFleetData().removeFleetMember(copy.getFlagship());
                assert template.getFleetData().getMembersListCopy().size()==2;
            }
            assert Opponents.allowsObjectives(id)==!tri:id;
            for (boolean objectives:List.of(true,false)) {
                var ctx=new BattleCreationContext(player,FleetGoal.ATTACK,fleet(true),FleetGoal.ATTACK);
                ctx.objectivesAllowed=objectives;
                Opponents.configure(id,ctx);
                assert ctx.objectivesAllowed==(objectives && !tri):id;
                assert ctx.aiRetreatAllowed==!(boss || patrol):id;
                assert ctx.enemyDeployAll==boss:id;
                assert ctx.fightToTheLast==(boss && entry!=Kol.YUKIONNA && entry!=Kol.NINMAH):id;
            }
        }
        assert checked==0 || checked==9;
        ui.optionSelected("","job/kol/ninaya");
        assert buttons.contains("fleet/preview") && buttons.contains("reroll") && !buttons.contains("objectives");
        ui.optionSelected("","job/kol/dawn");
        assert buttons.contains("objectives") && buttons.contains("start");

        missing.add(Kol.HEART.variant);
        assert Opponents.find(category,"").size()==18 && !Opponents.available("kol/heart");
        // Run without the optional jar. A stale enabled ID mustn't break another encounter.
        try {
            Opponents.snapshot("kol/scout");
            throw new AssertionError("Missing KnightsExpeditionsManager");
        } catch (IllegalStateException expected) { assert expected.getCause() instanceof LinkageError; }
        assert !Opponents.available("kol/scout") && Opponents.available("kol/patrol");
        assert Opponents.find(Opponents.Category.REMNANT,"").size()==9;
        assert campaignSettings.isEmpty();
        System.out.println("Knights of Ludd picker, battle rules and missing content passed. Checked "+checked+" installed flagships.");
    }
}
