package blackbox.dcr;
import data.scripts.combatanalytics.data.*;
import data.scripts.combatanalytics.damagedetection.*;
import data.scripts.combatanalytics.ExportCheck;
import data.scripts.combatanalytics.BlackBoxResult;
import patchlib.api.context.AfterContext;
import com.fs.starfarer.api.*;
import com.fs.starfarer.api.combat.*;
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
 public static void main(String[] args) throws Exception {
  Map<String,Object> map=new HashMap<>();
  List<MissileAPI> live=new ArrayList<>();
  map.put("getMissiles",live);map.put("getCustomData",new HashMap<>());
  WeaponAPI array=gun("microarray"), small=gun("micromissile"), cluster=gun("microcluster_left2");
  ShipAPI mael=ship("maelstrom",0,List.of(array,small)), haze=ship("haze",0,List.of(small)),coanda=ship("coanda",1,List.of(cluster));
  map.put("getShips",List.of(mael,haze,coanda));
  var e=stub(CombatEngineAPI.class,map);
  Global.setCombatEngine(e);
  Global.setSettings(stub(SettingsAPI.class,Map.of()));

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
  var c=new BlackBoxResult(r,"Test","The Answer",List.of(),"test");
  String output=c.details.missiles();

  assert output.contains("Player\tFleet\tAll\t\t\tDirect launchers\t30\t450.0\t14.25\t28\t57.0\t4.0\t\t\t1");
  assert output.contains("Enemy\tFleet\tAll\t\t\tDirect launchers\t6\t90.0\t3.0\t6\t12.0\t4.0\t\t\t0");
  assert output.contains("Thrush splits\t5\t75.0\t2.5\t5");
  assert output.contains("Built-in Array\t20\t300.0\t10.0\t20");
  assert output.contains("maelstrom\tmaelstrom\t\tSmall launchers\t5\t75.0\t2.0\t4");
  var summary=MissileReports.summarize(List.of(c.details));
  assert summary.enemy().count()==6 && summary.player().count()==30;
  assert summary.player().peak()==28 && summary.duration()==4;
  for (int j=0;j<68;j++) assert CampaignReports.load("old"+j).equals(CombatDetails.EMPTY);
  assert MissileReports.summarize(List.of(CombatDetails.of(c))).equals(summary);
  var prior=new CombatResult("old42","Test","Previous",200L,new Damage[0],16f,CombatGoal.BATTLE,List.of());
  String base=ExportCheck.tsv(List.of(c));
  assert ExportPatch.appendDetails(base,List.of(prior)).equals(base);
  ExportPatch.exportMicros(stub(AfterContext.class,Map.of("getArg",List.of(c),"getReturnValue",base)));
  assert exported.startsWith(base);
  String[] sections=exported.strip().split("\r\n\r\n");
  assert sections.length==5 : exported;
  assert sections[4].startsWith("Micromissile launches");
  for(String row:sections[4].lines().skip(1).toList()) assert row.split("\t",-1).length==16;
  assert MissileReports.summarize(List.of(CombatDetails.of(prior),c.details))==null;
  DetectionPatch.startMicros(init);
  tick(map,2);
  p.pickMissileAI(shot(haze,small),haze);
  var r2=new DamageDetectorResult();r2.combatId="c88a1224";r2.combatDurationSeconds=2;
  DetectionPatch.finishMicros(stub(AfterContext.class,Map.of("getInferredReturnValue",r2)));
  var both=MissileReports.summarize(List.of(c.details,CombatDetails.take(r2.combatId)));
  assert both.player().count()==31 && both.duration()==6 && both.player().peak()==28;
  assert disk.isEmpty();
  DetectionPatch.startMicros(init);tick(map,2);
  r2.combatId="unfired";
  DetectionPatch.finishMicros(stub(AfterContext.class,Map.of("getInferredReturnValue",r2)));
  var unused=MissileReports.summarize(List.of(CombatDetails.take("unfired")));
  assert unused!=null && unused.player().count()==0 && unused.enemy().count()==0;
  map.put("getShips",List.of());
  DetectionPatch.startMicros(init);tick(map,2);
  r2.combatId="noMicros";
  DetectionPatch.finishMicros(stub(AfterContext.class,Map.of("getInferredReturnValue",r2)));
  assert MissileReports.summarize(List.of(CombatDetails.take("noMicros")))==null;
  assert disk.isEmpty();
  System.out.println("PASS: creation, scans, pause, Thrush, zero ships, two fleets, DCR export, summaries, history, reloading and reset.");
 }
}
