package blackbox;

import blackbox.BatchReport.*;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import com.fs.starfarer.api.combat.ShipHullSpecAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import data.scripts.combatanalytics.BlackBoxResult;
import data.scripts.combatanalytics.damagedetection.DamageDetectorResult;
import data.scripts.combatanalytics.data.*;
import java.util.*;

import static blackbox.Tests.*;

final class HullTests {
    static void run(InteractionDialogAPI dialog) throws Exception {
        var preview=fleet(false);
        for (String id:List.of("nova","SKR_nova","nova")) {
            var hull=stub(ShipHullSpecAPI.class,(k,a)->switch(k) {
                case "getHullId" -> id;
                case "getHullName" -> "Nova";
                default -> null;
            });
            preview.getFleetData().addFleetMember(stub(FleetMemberAPI.class,(k,a)->k.equals("getHullSpec")?hull:null));
        }
        assert new FleetChoice("test","Both",List.of(preview),"").roster().equals("2x Nova [nova], Nova [SKR_nova]");
        var enemy=new FleetChoice("test","Test",List.of(fleet(true)),"");
        var b=new Batch(enemy,2,2,true,false,ObjectiveLayout.OFF,null,false);
        b.launch(dialog);
        var a=new Ship("a","One",HullSize.CRUISER,"Nova",100,80,0,40,"","nova",ShipStatus.OK,"",0);
        var z=new Ship("b","Two",HullSize.CRUISER,"Nova",100,0,0,45,"","SKR_nova",ShipStatus.DESTROYED,"",0);
        var target=new Ship("c","Three",HullSize.CRUISER,"Ice",100,80,1,20,"","ice",ShipStatus.OK,"",0);
        var raw=new DamageDetectorResult();
        raw.combatId="distinct";
        raw.combatDurationSeconds=60;
        raw.damages=new Damage[]{new Damage("distinct","Arc",70,20,10,0,false,a,target,1),
                new Damage("distinct","Arc",500,200,200,0,false,z,target,1)};
        var combat=new BlackBoxResult(raw,"Test","Enemy",List.of(a,z,target),b.report.output,"DCR/001");
        b.report.complete(b,combat,true,combat.export().firstFile());
        b.report.checkpoint(true);
        assert b.report.finish(1).startsWith("Open Report.html");
        var report=b.report.result();
        assert new BatchHistory().remember(report);
        for (var r:List.of(report,new BatchHistory().recent().get(0))) {
            var first=new Hull(0,"Nova","nova");
            var second=new Hull(0,"Nova","SKR_nova");
            assert r.ships.size()==3 && r.weapons.size()==2:r.ships.keySet();
            assert r.ships.get(first).perShip()==100 && r.ships.get(second).perShip()==900;
            assert r.ships.get(first).survival()==100 && r.ships.get(second).survival()==0;
            assert r.weapons.get(new Weapon(first,"Arc")).shipDamage()==100;
            assert r.weapons.get(new Weapon(second,"Arc")).shipDamage()==900;
            assert r.totals[0].shipDamage()==1000;
            assert r.label(new Hull(1,"Ice","ice")).equals("Ice");
            var screen=new BatchIntelTests.Screen(700);
            var view=new BatchIntel(r);
            for (var tab:List.of(BatchIntel.Tab.REPORT,BatchIntel.Tab.SHIPS,BatchIntel.Tab.WEAPONS)) {
                screen.open(view,tab);
                assert screen.text.toString().contains("Nova [nova]") && screen.text.toString().contains("Nova [SKR_nova]"):screen.text;
            }
        }
        String html=files.get(b.report.output.path()+"Report.html");
        assert html.contains("Nova [nova]") && html.contains("Nova [SKR_nova]") && !html.contains("Ice [ice]");
        for (String file:List.of("ships","weapons")) {
            var rows=files.get(b.report.output.path()+"Data/"+file+".tsv").lines().toList();
            assert rows.get(0).endsWith("\tHull ID");
            for (String id:List.of("nova","SKR_nova")) assert rows.stream().filter(row->row.endsWith("\t"+id)).count()==1;
        }
        assert new Hull(0,"Nova","nova").equals(new Hull(0,"Other designation","nova"));
        assert !new Hull(0,"Nova","nova").equals(new Hull(1,"Nova","nova"));
        assert !new Hull(0,"Nova",null).equals(new Hull(0,"Ice",""));
        System.out.println("Distinct Nova hulls passed in preview, DCR aggregation, exports, Intel and history.");
    }
}
