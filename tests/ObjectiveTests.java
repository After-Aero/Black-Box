package blackbox;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.impl.combat.BattleCreationPluginImpl;
import com.fs.starfarer.api.mission.MissionDefinitionAPI;
import org.lwjgl.util.vector.Vector2f;
import java.util.*;
import static blackbox.Tests.*;

public class ObjectiveTests {
    // Run RC10's real battle setup with the PatchLib agent. No star system or graphics needed.
    private static List<BattleObjectiveAPI> place(Batch b,int terrainRolls) {
        var points=new ArrayList<BattleObjectiveAPI>();
        var map=stub(MissionDefinitionAPI.class,(k,a)->{
            if (k.equals("addObjective")) points.add(stub(BattleObjectiveAPI.class,(s,x)->switch(s) {
                case "getType" -> a[2];
                case "getLocation" -> new Vector2f((float)a[0],(float)a[1]);
                default -> null;
            }));
            return null;
        });
        new BattleCreationPluginImpl() {
            @Override protected void createMap(Random random) {
                for (int i=0;i<terrainRolls;i++) random.nextFloat();
            }
        }.initBattle(b.context,map);
        return points;
    }

    private static List<ObjectiveLayout.Point> vanillaDiagonal() {
        var points=new ArrayList<ObjectiveLayout.Point>();
        new BattleCreationPluginImpl() {
            void generate() {
                width=24000; height=18000; xPad=2000; yPad=3000;
                loader=stub(MissionDefinitionAPI.class,(k,a)->{
                    if (k.equals("addObjective"))
                        points.add(new ObjectiveLayout.Point((String)a[2],Math.round((float)a[0]),Math.round((float)a[1])));
                    return null;
                });
                // Seed the stock objective roll directly, after terrain generation.
                addObjectives(loader,4,new Random(2));
            }
        }.generate();
        return points;
    }

    public static void run() throws Exception {
        var player=fleet(true);
        setup(player);
        assert ObjectiveLayout.VANILLA_DIAGONAL.points.equals(vanillaDiagonal());
        var dialog=stub(InteractionDialogAPI.class,(s,x)->null);
        var unique=new HashSet<Set<ObjectiveLayout.Point>>();
        for (var layout:ObjectiveLayout.values()) {
            var enemy=fleet(true);
            var b=new Batch(new FleetChoice("test","Test",List.of(enemy),""),2,2,true,false,layout,null,false);
            BlackBox.batch=b;
            for (int i=0;i<2;i++) {
                b.launch(dialog);
                assert b.context.objectivesAllowed==(layout!=ObjectiveLayout.OFF);
                assert b.context.forceObjectivesOnMap==layout.fixed();
                if (layout==ObjectiveLayout.RANDOM) b.context.forceObjectivesOnMap=true;
                var points=place(b,53*i);
                if (layout.fixed()) {
                    Collections.reverse(points);
                    assert points.size()==4 && layout.matches(points):layout;
                    assert !layout.matches(points.subList(1,4));
                    if (layout!=ObjectiveLayout.VANILLA_DIAGONAL)
                        assert layout.points.stream().allMatch(p->layout.points.contains(p.opposite()));
                    unique.add(Set.copyOf(layout.points));
                } else if (layout==ObjectiveLayout.RANDOM) assert points.size()>=3;
                else assert points.isEmpty();
                checkController(b,false,points,false);
                if (i==0) {
                    checkReport(b,true);
                    assert files.get(b.report.output.path()+"Data/batch.tsv").strip().endsWith("\t"+layout.label+"\tAdmiral AI");
                }
                enemy.getFleetData().addFleetMember(member(variant(),null));
            }
            if (layout.fixed()) {
                b.launch(dialog);
                var changed=place(b,0);
                changed.remove(0);
                checkController(b,false,changed,true);
                b.exportResult(null,null);
                assert b.completed==1 && files.get(b.report.output.path()+"Data/runs.tsv").contains("objective layout");
            }
        }
        assert unique.size()==7;
        var normal=new Batch(new FleetChoice("test","Normal",List.of(fleet(true)),""),1,2,true,false,ObjectiveLayout.RANDOM,null,false);
        normal.launch(dialog);
        assert place(normal,0).isEmpty();
        normal.context.forceObjectivesOnMap=true;
        assert place(normal,0).size()>=3;
        BlackBox.batch=null;
        System.out.println("Objective layouts passed with RC10 battle creation, including changed fleet size and terrain rolls.");
    }
}
