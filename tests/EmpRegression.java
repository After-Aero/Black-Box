package blackbox.dcr;

import com.fs.starfarer.api.*;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.combat.ShipEngineControllerAPI.ShipEngineAPI;
import com.fs.starfarer.api.combat.listeners.ApplyDamageResultAPI;
import data.scripts.combatanalytics.damagedetection.*;
import data.scripts.combatanalytics.data.*;
import org.lwjgl.util.vector.Vector2f;
import patchlib.api.context.AfterContext;
import java.lang.reflect.Proxy;
import java.util.*;

public final class EmpRegression {
    interface Handler { Object call(String name, Object[] args); }
    static <T> T mock(Class<T> type, Handler h) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class[]{type}, (o,m,a) -> {
            if (m.getName().equals("hashCode")) return System.identityHashCode(o);
            if (m.getName().equals("equals")) return o == a[0];
            Object result = h.call(m.getName(),a);
            if (result != null) return result;
            if (m.getReturnType()==boolean.class) return false;
            if (m.getReturnType()==float.class) return 0f;
            if (m.getReturnType()==int.class) return 0;
            return null;
        }));
    }
    static void check(boolean b,String msg) { if (!b) throw new AssertionError(msg); }

    static class Part {
        float hp=100;
        boolean disabled;
        Object get(String s,Object[] a) {
            return switch (s) {
                case "getCurrHealth","getHitpoints" -> hp;
                case "isDisabled" -> disabled;
                default -> null;
            };
        }
    }
    static boolean patched;
    static float time;
    static boolean covered=true;
    static final Part weapon=new Part(), engine=new Part(), damaged=new Part();
    static final ShipEngineAPI thruster=mock(ShipEngineAPI.class,engine::get);
    static final ShipEngineControllerAPI controller=mock(ShipEngineControllerAPI.class,
            (s,a)->s.equals("getShipEngines")?List.of(thruster):null);
    static final ShieldAPI shield=mock(ShieldAPI.class,(s,a)->s.equals("isWithinArc")?covered:null);
    static ShipAPI ship(String id,int owner) {
        var guns=List.of(mock(WeaponAPI.class,weapon::get),mock(WeaponAPI.class,damaged::get));
        return mock(ShipAPI.class,(s,a)->switch(s) {
            case "getOriginalOwner","getOwner" -> owner;
            case "getId","getName" -> id;
            case "getHullSize" -> ShipAPI.HullSize.DESTROYER;
            case "getAllWeapons" -> guns;
            case "getHitpoints" -> 5000f;
            case "isAlive" -> true;
            case "getEngineController" -> controller;
            case "getShield" -> shield;
            default -> null;
        });
    }
    static final ShipAPI src=ship("Vapor",0), dst=ship("Coanda",1);
    static final WeaponAPI nocturne=mock(WeaponAPI.class,(s,a)->switch(s){
        case "getShip" -> src;
        case "getDisplayName" -> "Nocturne EMP Array";
        case "getId" -> "diableavionics_nocturne";
        default -> null;
    });
    static final DamageAPI damage=mock(DamageAPI.class,(s,a)->switch(s){
        case "getType" -> DamageType.KINETIC;
        case "getFluxComponent" -> 900f;
        default -> null;
    });
    static final BeamAPI beam=mock(BeamAPI.class,(s,a)->switch(s){
        case "getSource" -> src;
        case "getWeapon" -> nocturne;
        case "getDamage" -> damage;
        default -> null;
    });
    static final CombatEngineAPI combat=mock(CombatEngineAPI.class,
            (s,a)->s.equals("getTotalElapsedTime")?time:null);
    static final Map<String,String> disk=new HashMap<>();
    static final SettingsAPI settings=mock(SettingsAPI.class,(s,a)->switch(s) {
        case "writeTextFileToCommon" -> disk.put((String)a[0],(String)a[1]);
        case "fileExistsInCommon" -> disk.containsKey(a[0]);
        case "readTextFileFromCommon" -> disk.get(a[0]);
        default -> null;
    });
    static AfterContext context(Object returned,Object...args) {
        return mock(AfterContext.class,(s,a)-> switch(s){
            case "getArg" -> args[(int)a[0]];
            case "getReturnValue","getInferredReturnValue" -> returned;
            default -> null;
        });
    }
    static EmpArcEntityAPI arc(boolean hitShield) {
        covered=hitShield;
        EmpArcEntityAPI arc=mock(EmpArcEntityAPI.class,(s,a)->null);
        DamageCollector.beginWeaponEffect(beam);
        DamageCollector.empArcSpawned(arc,src);
        EmpArcPatch.spawned(context(arc,src,new Vector2f(),dst,dst));
        DamageCollector.endEffect();
        return arc;
    }
    static void hit(Object param,float hull,float armor,float emp,Runnable change) {
        DamageCollector.beginHit(dst,param,src);
        if (!patched) EmpHitPatch.begin(context(null,dst,param,src));
        change.run();
        var result=mock(ApplyDamageResultAPI.class,(s,a)->switch(s) {
            case "getDamageToHull" -> hull;
            case "getTotalDamageToArmor" -> armor;
            case "getEmpDamage" -> emp;
            default -> null;
        });
        DamageCollector.endHit(damage,result);
        if (!patched) EmpRecordPatch.record(context(null,new DamageRecord(time,
                param==beam?DamageSourceKind.BEAM:DamageSourceKind.EMP_ARC,src,"Nocturne EMP Array",
                dst,DamageType.ENERGY,hull,armor,0,emp,0)));
        if (!patched) EmpHitPatch.end(context(null));
    }
    static CombatResult result(String id) {
        return new CombatResult(id,"","",0L,new data.scripts.combatanalytics.data.Damage[0],1f,data.scripts.combatanalytics.data.CombatGoal.BATTLE,List.of());
    }

    static CombatResult fighterDamage() {
        var source=new Ship("a","One",ShipAPI.HullSize.FRIGATE,"Vapor",100,80,0,6,"","vapor",ShipStatus.OK,"",0);
        var target=new Ship("b","Two",ShipAPI.HullSize.DESTROYER,"Coanda",100,0,1,10,"","coanda",ShipStatus.OK,"",0);
        var fighter=DamageByTarget.fighterTarget("separate",1);
        var damages=new Damage[]{
            new Damage("separate","Gun",10,20,30,40,false,source,target,1),
            new Damage("separate","Gun",1,2,3,4,false,source,fighter,1)
        };
        var result=new CombatResult("separate","Test","Target",10000L,damages,2f,CombatGoal.BATTLE,List.of(source,target));
        var totals=DamageByTarget.from(Arrays.asList(result.weaponShipDamages));
        check(totals.ships()==60 && totals.fighters()==6,"physical ship and fighter damage counted once: "+totals);
        return result;
    }

    public static void main(String[] args) {
        patched = args.length>0;
        Global.setSettings(settings);
        Global.setCombatEngine(combat);
        damaged.disabled=true;
        DamageCollector.start(combat,true);
        DetectionPatch.startMicros(context(null,combat));
        EmpHitPatch.skip(null); EmpHitPatch.abort(null);
        arc(true); // no impact
        var through=arc(true);
        covered=false;
        hit(through,0,0,450,()->{ weapon.hp=0; damaged.hp=0; });
        time=.05f; weapon.disabled=true; EmpTracker.advance();
        hit(arc(true),0,0,450,()->{});
        hit(arc(false),0,0,450,()->{engine.hp=0;engine.disabled=true;});
        weapon.hp=100;weapon.disabled=false;
        hit(beam,1,1,90,()->{weapon.hp=0;weapon.disabled=true;});
        hit(beam,50,0,0,()->{});
        var original=DamageCollector.stop();

        check(original.total.emp==1440,"DCR total");
        check(original.groups.stream().anyMatch(g->g.kind==DamageSourceKind.EMP_ARC
                && g.weaponName.equals("Nocturne EMP Array") && g.emp==1350),"base arc attribution");
        var r=new DamageDetectorResult(); r.combatId="abc"; r.combatDurationSeconds=1;
        DetectionPatch.finishMicros(context(r));
        String rows=CombatDetails.take("abc").emp();
        check(disk.isEmpty(),"EMP wrote an auxiliary file");

        check(rows.lines().count()==3,"aggregation");
        check(rows.contains("EMP_ARC\tThrough shield\t2\t900.0\t1\t0\t0\t0"),"piercing / delayed disable");
        check(rows.contains("EMP_ARC\tExposed\t1\t450.0\t0\t1\t0\t0"),"exposed / immediate disable");
        check(rows.contains("BEAM\tArmor + hull\t1\t90.0\t0\t0\t1\t0"),"mixed");
        check(rows.lines().allMatch(line->line.split("\t",-1).length==17),"columns");
        // Existing campaign reports can still read either of the two historical locations.
        disk.put("DetailedCombatResults/DCR_EMP_abc.data",rows);
        var select=List.of(result("old"),result("abc"));
        String originalTsv="original\r\n";
        check(ExportPatch.appendDetails(originalTsv,List.of(select.get(0)))==originalTsv,"no backfill");
        String report=ExportPatch.appendDetails(originalTsv,select);
        check(report.startsWith(originalTsv+"\r\nEMP damage by target\r\n") && report.endsWith(rows),"multi export");
        CampaignReports.onLoad();
        check(ExportPatch.appendDetails(originalTsv,select).equals(report),"disk reload");
        check(CampaignReports.load("abc").emp().equals(rows),"cache");
        check(ReportRows.clean("=foo\n\t").equals("'=foo  "),"escaping");
        if (patched) {
            fighterDamage();
            String sample = "abc\tPlayer\tFleet\tAll\t\t\tDirect launchers\t10\t60\t1\t2\t6\t6\t\t\t0\r\n";
            disk.put("DCR_Micros_abc.data",sample);
            CampaignReports.onLoad();
            String full=data.scripts.combatanalytics.ExportCheck.tsv(select);
            check(full.contains(sample) && full.endsWith(rows) && full.contains("EMP damage by target"),"combined DCR TSV");
            check(MissileReports.summarize(List.of(CampaignReports.load("abc"))).player().count()==10,"existing summary");
            check(!data.scripts.combatanalytics.ExportCheck.tsv(List.of(select.get(0))).contains("EMP damage by target"),"old DCR export");
            System.out.println("DCR TSV + micromissiles + EMP verified");
        }
        System.out.println("PASS");
    }
}
