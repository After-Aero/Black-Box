package blackbox.dcr;
import data.scripts.combatanalytics.data.*;
import data.scripts.combatanalytics.damagedetection.*;
import data.scripts.combatanalytics.ExportCheck;
import data.scripts.combatanalytics.BlackBoxResult;
import patchlib.api.context.AfterContext;
import com.fs.starfarer.api.*;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.loading.MissileSpecAPI;
import java.util.*;
import java.lang.reflect.Proxy;
class MetricTest {
 static Map<String,String> disk=new HashMap<>();
 static String exported;
 static void tick(Map<String,Object> map,float secs){map.put("getTotalElapsedTime",secs);DetectionPatch.countMicros(null);}
 static <T> T stub(Class<T> c,Map<String,Object> vals) {
  return c.cast(Proxy.newProxyInstance(c.getClassLoader(),new Class[]{c},(p,m,a)-> {
   if (m.getName().equals("writeTextFileToCommon")) { disk.put((String)a[0],(String)a[1]);return null; }
   if (m.getName().equals("fileExistsInCommon"))return disk.containsKey(a[0]);
   if (m.getName().equals("readTextFileFromCommon"))return disk.get(a[0]);
   if (m.getName().equals("setReturnValue")){exported=(String)a[0];return null; }
   if (vals.containsKey(m.getName())) return vals.get(m.getName());
   if(m.getReturnType()==boolean.class)return false;
   if(m.getReturnType()==int.class)return 0;
   if(m.getReturnType()==float.class)return 0f;
   return null;
  }));
 }
 static MissileAPI shot(ShipAPI s,WeaponAPI w){
  return stub(MissileAPI.class,Map.of("getWeapon",w,"getSource",s,"getProjectileSpecId","diableavionics_micromissile","getHitpoints",25f));
 }
 static WeaponAPI gun(String id) {return stub(WeaponAPI.class, Map.of("getId","diableavionics_"+id));}
 static ShipAPI ship(String hull,int side,List<WeaponAPI> weapons) {
  return stub(ShipAPI.class,Map.of("getHullSpec",stub(ShipHullSpecAPI.class,Map.of("getHullId","diableavionics_"+hull)),"getOriginalOwner",side,"isAlive",true,"getId",hull,"getAllWeapons",weapons));
 }
 static ShipAPI valiant(String id,WeaponAPI launcher) {
  return stub(ShipAPI.class,Map.of("getHullSpec",stub(ShipHullSpecAPI.class,Map.of("getHullId","diableavionics_valiant")),
    "getOriginalOwner",0,"isAlive",true,"isFighter",true,"getId",id,"getAllWeapons",List.of(launcher)));
 }
 static void saturation(CombatEngineAPI e,Map<String,Object> map,List<MissileAPI> live) {
  var r=new DamageDetectorResult(); r.combatId="coverage";r.combatDurationSeconds=3;
  var swarmer=gun("itanolauncher");
  var first=valiant("first",swarmer);
  var replacement=valiant("replacement",swarmer);
  var thrush=gun("thrush");
  var late=ship("late",0,List.of(thrush));
  live.clear();
  map.put("getShips",List.of(first));
  Micromissiles.begin(e);
  for (int i=0;i<3;i++) live.add(shot(first,swarmer));
  tick(map,1);
  map.put("getShips",List.of(replacement,late));
  live.clear();
  live.add(shot(replacement,swarmer));
  for (int i=0;i<5;i++) live.add(shot(late,thrush));
  tick(map,2);
  live.clear();tick(map,3);
  String rows=Micromissiles.finish(r);
  assert rows.contains("valiant\tfirst\t\tMicro Swarmer\t3") && rows.contains("valiant\treplacement\t\tMicro Swarmer\t1");
  assert rows.contains("Hull\tdiableavionics_valiant\t\t\tMicro Swarmer\t4");
  assert rows.contains("Direct launchers\t4\t80.0\t1.333\t3\t4.0");
  assert rows.contains("Direct + Thrush\t9\t180.0\t3.0\t6\t9.0"):rows;

  // Neither the idle fighter nor the late Thrush gets a shot off.
  map.put("getShips",List.of(first));
  Micromissiles.begin(e);
  tick(map,1);
  map.put("getShips",List.of(first,late));tick(map,3);
  var idle=MissileReports.summarize(List.of(new CombatDetails(Micromissiles.finish(r),""))).player();
  assert idle.directFights==1 && idle.thrushFights==1 && idle.coveredFights==1;
  assert idle.launchesPerMinute()==0 && idle.meanAirborne()==0 && idle.peak==0 && idle.splits==0;

  var weapons=List.of("micromissile","microbuiltin","microcluster","microcluster2","microcluster_left",
    "microcluster_left2","microarray","microarrayM","itanolauncher","unrelated").stream().map(MetricTest::gun).toList();
  var all=ship("all",1,weapons);
  map.put("getShips",List.of(all));
  Micromissiles.begin(e);
  for (var w:weapons) live.add(shot(all,w));
  tick(map,1);
  live.clear();
  map.put("getShips",List.of(all,ship("late",1,List.of(thrush))));tick(map,3);
  rows=Micromissiles.finish(r);
  assert rows.contains("Direct launchers\t9\t180.0\t3.0\t9\t9.0");
  assert rows.contains("Direct + Thrush\t9\t180.0\t3.0\t9\t9.0") && rows.contains("Other\t1\t");
 }
 static void withoutProjectile() {
  int[] lookups={0};
  Global.setSettings(EmpRegression.mock(SettingsAPI.class,(method,args)->{
   if (method.equals("getMissileSpec")) {
    assert args[0].equals("diableavionics_micromissile");
    lookups[0]++;
   }
   return null;
  }));
  var engine=EmpRegression.mock(CombatEngineAPI.class,(method,args)->{
   if (method.equals("getShips") || method.equals("getMissiles")) throw new AssertionError(method);
   return method.equals("getTotalElapsedTime")?1f:null;
  });
  var missile=EmpRegression.mock(MissileAPI.class,(method,args)->{throw new AssertionError(method);});
  DetectionPatch.startMicros(stub(AfterContext.class,Map.of("getArg",engine)));
  Micromissiles.launch(missile,null);
  for (int i=0;i<600;i++) DetectionPatch.countMicros(null);
  assert lookups[0]==1;
  var r=new DamageDetectorResult();r.combatId="absent";r.combatDurationSeconds=10;
  DetectionPatch.finishMicros(stub(AfterContext.class,Map.of("getInferredReturnValue",r)));
  assert CombatDetails.take("absent").equals(CombatDetails.EMPTY);
 }
 public static void main(String[] args) throws Exception {
  withoutProjectile();
  Map<String,Object> map=new HashMap<>();
  List<MissileAPI> live=new ArrayList<>();
  map.put("getMissiles",live);map.put("getCustomData",new HashMap<>());
  WeaponAPI array=gun("microarray"), small=gun("micromissile"), cluster=gun("microcluster_left2");
  ShipAPI mael=ship("maelstrom",0,List.of(array,small)), haze=ship("haze",0,List.of(small)),coanda=ship("coanda",1,List.of(cluster));
  map.put("getShips",List.of(mael,haze,coanda));
  var e=stub(CombatEngineAPI.class,map);
  Global.setCombatEngine(e);
  Global.setSettings(stub(SettingsAPI.class,Map.of("getMissileSpec",stub(MissileSpecAPI.class,Map.of()))));

  var init=stub(AfterContext.class,Map.of("getArg",e));
  DetectionPatch.startMicros(init);
  var p=new blackbox.BlackBox();

  for(int i=0;i<20;i++) live.add(shot(mael,array));
  for(int i=0;i<4;i++){ live.add(shot(mael,small));live.add(shot(haze,small)); }
  for(int i=0;i<6;i++)live.add(shot(coanda,cluster));
  for(int i=0;i<5;i++)live.add(shot(haze,gun("thrush")));
  for(MissileAPI x:live) {assert p.pickMissileAI(x,x.getSource())==null;p.pickMissileAI(x,x.getSource());}
  p.pickMissileAI(shot(mael,small),mael);

  tick(map,1);tick(map,2);
  map.put("isPaused",true);tick(map,9);map.put("isPaused",false);
  live.clear();live.add(shot(haze,small));tick(map,3);live.clear();tick(map,4);
  var r=new DamageDetectorResult();r.combatId="ab42cd07";r.combatDurationSeconds=4;
  DetectionPatch.finishMicros(stub(AfterContext.class,Map.of("getInferredReturnValue",r)));
  assert disk.isEmpty();
  r.damages=new Damage[0];
  var c=new BlackBoxResult(r,"Test","The Answer",List.of(),blackbox.ExportFiles.reports(1234,"Metrics"),"test");
  String output=c.details.missiles();

  assert output.contains("Player\tFleet\tAll\t\t\tDirect launchers\t30\t450.0\t14.25\t28\t57.0\t4.0\t\t\t1");
  assert output.contains("Player\tSaturation\tAll\t\t\tDirect + Thrush\t35\t525.0\t16.75\t33\t67.0\t4.0\t\t\t1");
  assert !output.contains("Enemy\tSaturation");
  assert output.contains("Enemy\tFleet\tAll\t\t\tDirect launchers\t6\t90.0\t3.0\t6\t12.0\t4.0\t\t\t0");
  assert output.contains("Thrush splits\t5\t75.0\t2.5\t5");
  assert output.contains("Built-in Array\t20\t300.0\t10.0\t20");
  assert output.contains("maelstrom\tmaelstrom\t\tSmall launchers\t5\t75.0\t2.0\t4");
  var summary=MissileReports.summarize(List.of(c.details));
  assert summary.enemy().direct==6 && summary.player().direct==30;
  assert summary.player().peak==33 && summary.player().directSeconds==4 && summary.enemy().directSeconds==4;
  assert summary.player().splits==5 && summary.player().meanAirborne()==16.75;
  for (int j=0;j<68;j++) assert CampaignReports.load("old"+j).equals(CombatDetails.EMPTY);
  assert MissileReports.summarize(List.of(CombatDetails.of(c))).player().peak==33;
  var prior=new CombatResult("old42","Test","Previous",200L,new Damage[0],16f,CombatGoal.BATTLE,List.of());
  String base=ExportCheck.tsv(List.of(c));
  assert ExportPatch.appendDetails(base,List.of(prior)).equals(base);
  ExportPatch.exportMicros(stub(AfterContext.class,Map.of("getArg",List.of(c),"getReturnValue",base)));
  assert exported.startsWith(base);
  String[] sections=exported.strip().split("\r\n\r\n");
  assert sections.length==5 : exported;
  assert sections[4].startsWith("Micromissile launches");
  for(String row:sections[4].lines().skip(1).toList()) assert row.split("\t",-1).length==16;
  var withPrior=MissileReports.summarize(List.of(CombatDetails.of(prior),c.details));
  assert withPrior.player().direct==30 && withPrior.player().coveredSeconds==4 && withPrior.enemy().direct==6;
  map.put("getShips",List.of(haze));
  DetectionPatch.startMicros(init);
  tick(map,2);
  p.pickMissileAI(shot(haze,small),haze);
  var r2=new DamageDetectorResult();r2.combatId="c88a1224";r2.combatDurationSeconds=2;
  DetectionPatch.finishMicros(stub(AfterContext.class,Map.of("getInferredReturnValue",r2)));
  var both=MissileReports.summarize(List.of(c.details,CombatDetails.take(r2.combatId)));
  assert both.player().direct==31 && both.player().directSeconds==6 && both.player().peak==33;
  assert both.player().meanAirborne()==67d/6 && both.player().splits==5;
  assert both.enemy().direct==6 && both.enemy().directSeconds==4 && both.enemy().meanAirborne()==3;
  assert disk.isEmpty();
  map.put("getShips",List.of(mael,haze,coanda));
  DetectionPatch.startMicros(init);tick(map,2);
  r2.combatId="unfired";
  DetectionPatch.finishMicros(stub(AfterContext.class,Map.of("getInferredReturnValue",r2)));
  var unused=MissileReports.summarize(List.of(CombatDetails.take("unfired")));
  assert unused.lines()==2 && unused.player().direct==0 && unused.enemy().direct==0;
  map.put("getShips",List.of());
  DetectionPatch.startMicros(init);tick(map,2);
  r2.combatId="noMicros";
  DetectionPatch.finishMicros(stub(AfterContext.class,Map.of("getInferredReturnValue",r2)));
  assert MissileReports.summarize(List.of(CombatDetails.take("noMicros"))).lines()==0;
  var thrush=gun("thrush");
  var carrier=ship("carrier",1,List.of(thrush));
  map.put("getShips",List.of(carrier));
  live.add(shot(carrier,thrush));
  DetectionPatch.startMicros(init);tick(map,2);
  r2.combatId="split";
  DetectionPatch.finishMicros(stub(AfterContext.class,Map.of("getInferredReturnValue",r2)));
  var split=CombatDetails.take("split");
  assert split.missiles().contains("Thrush splits\t1") && !split.missiles().contains("\tFleet\t");
  var only=MissileReports.summarize(List.of(split));
  assert only.lines()==1 && only.enemy().splits==1 && only.enemy().directFights==0;
  assert only.enemy().meanAirborne()==1 && only.enemy().peak==1 && Double.isNaN(only.enemy().launchesPerMinute());
  saturation(e,map,live);
  assert disk.isEmpty();
  System.out.println("PASS: creation, scans, pause, Thrush, zero ships, two fleets, DCR export, summaries, history, reloading and reset.");
 }
}
