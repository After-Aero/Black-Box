package blackbox;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.ModManagerAPI;
import com.fs.starfarer.api.SettingsAPI;
import com.fs.starfarer.api.combat.BattleCreationContext;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetGoal;
import com.fs.starfarer.api.loading.HullModSpecAPI;
import java.util.*;
import static blackbox.Tests.*;

public class TaniaTests {
    private static ShipVariantAPI variant(Set<String> mods) {
        return stub(ShipVariantAPI.class,(k,a)->switch(k) {
            case "hasHullMod" -> mods.contains(a[0]);
            case "addMod" -> mods.add((String)a[0]);
            case "removeMod", "removePermaMod" -> mods.remove(a[0]);
            case "clone" -> variant(new HashSet<>(mods));
            default -> null;
        });
    }

    public static void main(String[] args) throws Exception {
        var player=fleet(true);
        setup(player);
        var category=Opponents.Category.TANIA;
        assert Opponents.find(category,"").isEmpty();
        var manager=stub(ModManagerAPI.class,(k,a)->"isModEnabled".equals(k) && Tania.MOD.equals(a[0]));
        boolean[] field={true};
        Global.setSettings(stub(SettingsAPI.class,(k,a)->switch(k) {
            case "getModManager" -> manager;
            case "getHullModSpec" -> field[0]?stub(HullModSpecAPI.class,(s,x)->null):null;
            default -> null;
        }));
        var keys=Opponents.find(category,"");
        if (args.length>0 && !args[0].equals("7")) {
            assert keys.size()==Integer.parseInt(args[0]):keys;
            assert !keys.contains("tania/redemption");
            assert Opponents.find(Opponents.Category.THREAT,"").size()==8;
            System.out.println("Missing Tania builders isolated, remaining fleets: "+keys);
            return;
        }
        assert keys.size()==7:keys;
        assert Opponents.find(category,"joseph").equals(List.of("tania/redemption"));
        for (String id:keys) {
            var preview=Opponents.snapshot(id).get(0);
            var reroll=Opponents.snapshot(id).get(0);
            assert preview!=reroll && preview.getCommander()!=reroll.getCommander();
            assert preview.getFlagship().getVariant().getHullVariantId().equals(id);
            assert reroll.getFlagship().getVariant().getHullVariantId().equals(id);
            var source=fleet(false);
            var markers=new HashSet<>(List.of("tania_asteroid_spawner","tania_final_boss_fail_trigger","other"));
            source.getFleetData().addFleetMember(member(variant(markers),source.getCommander()));
            var copy=Tania.encounter(id).extract(source);
            var flag=copy.getFlagship();
            assert flag.getCaptain()==copy.getCommander() && copy.getCommander()!=source.getCommander();
            assert flag.getVariant().hasHullMod("other");
            assert !flag.getVariant().hasHullMod("tania_asteroid_spawner");
            assert !flag.getVariant().hasHullMod("tania_final_boss_fail_trigger");
            assert markers.size()==3;
            var ctx=new BattleCreationContext(player,FleetGoal.ATTACK,copy,FleetGoal.ATTACK);
            ctx.objectivesAllowed=true;
            ctx.setInitialDeploymentBurnDuration(4);
            ctx.setNormalDeploymentBurnDuration(3);
            Opponents.configure(id,ctx);
            assert !ctx.aiRetreatAllowed && ctx.fightToTheLast;
            assert ctx.enemyDeployAll==id.equals("tania/spies");
            assert ctx.objectivesAllowed==Opponents.allowsObjectives(id);
            assert ctx.objectivesAllowed==!(id.equals("tania/spies") || id.equals("tania/redemption"));
            assert ctx.getInitialDeploymentBurnDuration()==(id.equals("tania/ramirez")?20:4);
            assert ctx.getNormalDeploymentBurnDuration()==(id.equals("tania/ramirez")?15:3);
            assert flag.getVariant().hasHullMod("tania_asteroid_spawner2")==id.equals("tania/redemption");
        }
        field[0]=false;
        try {
            Tania.REDEMPTION.configure(new BattleCreationContext(player,FleetGoal.ATTACK,fleet(true),FleetGoal.ATTACK));
            throw new AssertionError("Missing boss field should disable Redemption");
        } catch (IllegalStateException expected) { assert expected.getMessage().contains("Redemption"); }
        assert Opponents.find(category,"").size()==6;
        assert Opponents.find(category,"redemption").isEmpty();
        assert campaignSettings.isEmpty();
        System.out.println("Seven Tania previews and rerolls without campaign spawns. Copies, battle flags, duel isolation and per-fleet failure passed.");
    }
}
