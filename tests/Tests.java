package blackbox;

import blackbox.observer.FleetObserver;

import com.fs.starfarer.api.*;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.characters.*;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.fleet.*;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.ui.*;
import data.scripts.combatanalytics.data.*;
import java.lang.reflect.Proxy;
import java.nio.file.*;
import java.util.*;
import java.util.function.BiFunction;
import org.lwjgl.input.Keyboard;
import org.lwjgl.util.vector.Vector2f;

// JVM fixtures only. No test classes or proxies are shipped in the game jar.
public class Tests {
    public static <T> T stub(Class<T> type,BiFunction<String,Object[],Object> f) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(),new Class[]{type},(self,m,a)-> {
            if(m.getName().equals("hashCode")) return System.identityHashCode(self);
            if(m.getName().equals("equals")) return self==a[0];
            Object r=f.apply(m.getName(),a);
            if(r!=null) return r;
            var t=m.getReturnType();
            if(t==boolean.class) return false;
            if(t==float.class) return 0f;
            if(t==long.class) return 0L;
            if(t==int.class) return 0;
            if(t==List.class || t==Collection.class) return List.of();
            if(t==Set.class) return Set.of();
            if(t==LinkedHashSet.class) return new LinkedHashSet<>();
            if(t==Map.class) return Map.of();
            return null;
        }));
    }
    static int ids;
    static final Map<String,Object> settings=new HashMap<>(Map.of("combatStepsPerFrame",3f,"combatSpeedMult",1.25f,"idleWhileWindowNotVisible",true));
    static final Map<String,Object> campaignSettings=new HashMap<>();
    static int dialogs;
    static InputEventAPI key(int code) {
        return stub(InputEventAPI.class,(k,a)->switch(k) {
            case "isKeyDownEvent","isShiftDown" -> true;
            case "getEventValue" -> code;
            default -> null;
        });
    }
    static final Map<String,String> files=new HashMap<>();
    static final MemoryAPI memory=stub(MemoryAPI.class,(k,a)->null);
    static PersonAPI person(){
        var stats=stub(MutableCharacterStatsAPI.class,(k,a)->k.equals("getCommandPoints")?new MutableStat(5):null);
        return stub(PersonAPI.class,(k,a)->switch(k) {
            case "getName" -> new FullName("Test","Pilot",FullName.Gender.ANY);
            case "getStats" -> stats;
            case "getMemoryWithoutUpdate" -> memory;
            case "getPersonalityAPI" -> stub(PersonalityAPI.class,(s,x)->"steady");
            default -> null;
        });
    }
    static ShipVariantAPI variant(){
        return variant("test_variant");
    }
    static ShipVariantAPI variant(String id){
        return stub(ShipVariantAPI.class,(k,a)->switch(k) {
            case "clone" -> variant(id);
            case "getHullVariantId" -> id;
            default -> null;
        });
    }
    static FleetMemberAPI member(ShipVariantAPI v,PersonAPI c){
        PersonAPI[] captain={c},admiral={null};
        String id="m"+(++ids);
        boolean[] flag={true};
        float[] cr={.7f};
        var tracker=stub(RepairTrackerAPI.class,(s,x)->switch(s) {
            case "getBaseCR" -> cr[0];
            case "getMaxCR" -> .7f;
            case "setCR" -> cr[0]=(float)x[0];
            default -> null;
        });
        return stub(FleetMemberAPI.class,(k,a)->switch(k) {
            case "getVariant" -> v;
            case "getId" -> id;
            case "setFleetCommanderForStats" -> admiral[0]=(PersonAPI)a[0];
            case "getFleetCommanderForStats" -> admiral[0];
            case "getCaptain" -> captain[0];
            case "setCaptain" -> captain[0]=(PersonAPI)a[0];
            case "getRepairTracker" -> tracker;
            case "getStatus" -> stub(FleetMemberStatusAPI.class,(s,x)->s.equals("getHullFraction")?1f:null);
            case "getHullId" -> "test_hull";
            case "getType" -> FleetMemberType.SHIP;
            case "getShipName" -> "A\tB";
            case "canBeDeployedForCombat" -> true;
            case "isFlagship" -> flag[0];
            case "setFlagship" -> flag[0]=(Boolean)a[0];
            default -> null;
        });
    }
    static CampaignFleetAPI fleet(boolean populated){
        PersonAPI[] commander={person()};
        long[] seed={0};
        var flags=stub(MemoryAPI.class,(k,a)->{
            if (a!=null && a.length>0 && com.fs.starfarer.api.impl.campaign.ids.MemFlags.SALVAGE_SEED.equals(a[0])) {
                if (k.equals("set")) seed[0]=(long)a[1];
                if (k.equals("getLong")) return seed[0];
            }
            return null;
        });
        var tags=new HashSet<String>();
        boolean[] station={false};
        List<FleetMemberAPI> members=new ArrayList<>();
        if(populated) members.add(member(variant(),commander[0]));
        var data=stub(FleetDataAPI.class,(k,a)->switch(k) {
            case "getNumMembers" -> members.size();
            case "getMembersListCopy","getCombatReadyMembersListCopy" -> new ArrayList<>(members);
            case "addFleetMember" -> {
                var m=a[0] instanceof String id?member(variant(id),null):(FleetMemberAPI)a[0];
                members.add(m);
                yield m;
            }
            case "removeFleetMember" -> members.remove(a[0]);
            case "setFlagship" -> {
                var lead=(FleetMemberAPI)a[0];
                lead.setCaptain(commander[0]);
                members.remove(lead);
                members.add(0,lead);
                yield null;
            }
            default -> null;
        });
        return stub(CampaignFleetAPI.class,(k,a)->switch(k){
            case "getCommander" -> commander[0];
            case "getTags" -> tags;
            case "addTag" -> tags.add((String)a[0]);
            case "hasTag" -> tags.contains(a[0]);
            case "setStationMode" -> station[0]=(boolean)a[0];
            case "isStationMode" -> station[0];
            case "getCommanderStats" -> commander[0].getStats();
            case "setCommander" -> commander[0]=(PersonAPI)a[0];
            case "getFaction" -> stub(FactionAPI.class,(s,x)->s.equals("getId")?"test":null);
            case "getFleetData" -> data;
            case "getFlagship" -> members.isEmpty()?null:members.get(0);
            case "getLocation","getLocationInHyperspace" -> new Vector2f();
            case "getDetectedRangeMod" -> new StatBonus();
            case "getMemoryWithoutUpdate" -> flags;
            case "getCargo" -> stub(CargoAPI.class,(s,x)->null);
            default -> null;
        });
    }
    static final Map<Class<?>,Object> registered=new HashMap<>();
    static void setup(CampaignFleetAPI original) {
        setup(original,Set.of());
    }
    static void setup(CampaignFleetAPI original,Set<String> mods) {
        var listeners=stub(com.fs.starfarer.api.campaign.listeners.ListenerManagerAPI.class,(k,a)->switch(k) {
            case "hasListenerOfClass" -> registered.containsKey(a[0]);
            case "addListener" -> {
                assert Boolean.TRUE.equals(a[1]);
                assert registered.putIfAbsent(a[0].getClass(),a[0])==null : "duplicate listener";
                yield null;
            }
            default -> null;
        });
        var ui=stub(CampaignUIAPI.class,(k,a)->{
            if (k.equals("showInteractionDialog")) { dialogs++; return true; }
            return null;
        });
        Global.setSector(stub(SectorAPI.class,(k,a)->switch(k) {
            case "getListenerManager" -> listeners;
            case "getPlayerFleet" -> original;
            case "getFaction" -> stub(FactionAPI.class,(s,x)->switch(s) {
                case "pickShip" -> List.of(new ShipRolePick((String)x[0]));
                case "getId" -> a[0];
                default -> null;
            });
            case "getCampaignUI" -> ui;
            case "getPersistentData" -> campaignSettings;
            default -> null;
        }));
        Global.setFactory(stub(FactoryAPI.class,(k,a)->switch(k) {
            case "createEmptyFleet" -> fleet(false);
            case "createPerson" -> person();
            case "createFleetMember" -> member((ShipVariantAPI)a[1],null);
            default -> null;
        }));
        Global.setSettings(stub(SettingsAPI.class,(k,a)->switch(k){
            case "getBoolean","getFloat" -> settings.get(a[0]);
            case "setBoolean","setFloat" -> settings.put((String)a[0],a[1]);
            case "getBattleSize" -> 400;
            case "getModManager" -> stub(ModManagerAPI.class,(s,x)->s.equals("isModEnabled") ? mods.contains(x[0]) : null);
            case "writeTextFileToCommon" -> files.put((String)a[0],(String)a[1]);
            case "fileExistsInCommon" -> files.containsKey(a[0]);
            case "readTextFileFromCommon" -> files.get(a[0]);
            default -> null;
        }));
    }
    static void checkController(Batch b,boolean cancel) {
        checkController(b,cancel,List.of(),false);
    }
    static void checkController(Batch b,boolean cancel,List<BattleObjectiveAPI> points,boolean mismatch) {
        var clock=new MutableStat(1);
        clock.modifyMult("SU_SpeedUpEveryFrame0",6);
        Map<String,Object> data=new HashMap<>();
        var ai=stub(AdmiralAIPlugin.class,(s,x)->null);
        assert FleetObserver.deployAllFor(b.context)==b.deploy;
        data.put(FleetObserver.ACTIVE_ADMIRAL,ai);
        if (FleetObserver.deployAllFor(b.context)) data.put(FleetObserver.DEPLOY_ALL_ADMIRAL,ai);
        boolean[] end={false};
        var engine=stub(CombatEngineAPI.class,(k,a)->switch(k) {
            case "isInCampaign" -> true;
            case "getContext" -> b.context;
            case "getObjectives" -> points;
            case "getCustomData" -> data;
            case "getFleetManager" -> stub(CombatFleetManagerAPI.class,(s,x)->s.equals("getAdmiralAI")?ai:null);
            case "getTimeMult" -> clock;
            case "endCombat" -> end[0]=true;
            default -> null;
        });
        assert FleetObserver.shouldObserve(engine);
        var plugin=new BlackBoxCombat();
        plugin.init(engine);
        plugin.advance(1,List.of());
        if (mismatch) {
            assert end[0] && !b.attached && b.stopped.contains("objective layout");
            return;
        }
        assert b.attached && Math.abs(clock.getModifiedValue()-1)<1e-5;
        assert (data.get(FleetObserver.DEPLOY_ALL_ADMIRAL)==ai)==b.deploy;
        if(cancel) plugin.processInputPreCoreControls(0,List.of(stub(InputEventAPI.class,(k,a)->switch(k) {
            case "isKeyDownEvent","isShiftDown" -> true;
            case "getEventValue" -> Keyboard.KEY_F9;
            default -> null;
        })));
        assert end[0]==cancel;
    }
    static void checkReport(Batch b,boolean won) throws Exception {
        String id="test"+b.completed;
        var player=b.context.getPlayerFleet().getFlagship();
        var enemy=b.context.getOtherFleet().getFlagship();
        var left=new Ship(player.getId(),"One",ShipAPI.HullSize.FRIGATE,"Vapor",100,80,0,6,"","vapor",ShipStatus.OK,"",0);
        var right=new Ship(enemy.getId(),"Two",ShipAPI.HullSize.DESTROYER,"Coanda",100,0,1,10,"","coanda",ShipStatus.DISABLED,"",0);
        var relay=member(variant(),null);
        var station=new Ship(relay.getId(),"First Relay",ShipAPI.HullSize.CAPITAL_SHIP,"Station",100,0,1,0,"","station",ShipStatus.OK,"",0);
        var d=new Damage(id,"Test",10,20,30,40,false,left,right,1);
        var raw=new data.scripts.combatanalytics.damagedetection.DamageDetectorResult();
        raw.combatId=id;
        raw.damages=won?new Damage[]{d,new Damage(id,"Test",10,0,100,0,false,left,station,1)}:new Damage[]{d};
        raw.combatDurationSeconds=60;
        var victory=stub(EngagementResultForFleetAPI.class,(k,a)->k.equals("getDeployed")?List.of(won?player:enemy):null);
        var defeat=stub(EngagementResultForFleetAPI.class,(k,a)->switch(k) {
            case "getDisabled" -> List.of(won?enemy:player);
            case "getDestroyed" -> won?List.of(relay):List.of();
            default -> null;
        });
        var result=stub(EngagementResultAPI.class,(k,a)->switch(k) {
            case "didPlayerWin" -> won;
            case "getWinnerResult" -> victory;
            case "getLoserResult" -> defeat;
            default -> null;
        });
        b.deployed.put(player.getId(),30d);
        b.exportResult(result,raw);
        assert left.status==(won?ShipStatus.OK:ShipStatus.DISABLED);
        assert right.status==(won?ShipStatus.DISABLED:ShipStatus.OK);
        if (won) {
            assert station.status==ShipStatus.DESTROYED;
            var detail=files.get(b.report.prefix+b.completed+"_ships.tsv");
            assert detail.lines().filter(line->line.contains("\t"+relay.getId()+"\t")).count()==1;
        }
    }
    static void jump(){
        List<Object> listeners=new ArrayList<>();
        Vector2f pos=new Vector2f();
        ShipAPI ship=stub(ShipAPI.class,(k,a)->switch(k){
            case "getOriginalOwner" -> 1;
            case "getFleetMember" -> member(variant(),null);
            case "getHitpoints" -> 100f;
            case "addListener" -> listeners.add(a[0]);
            case "getLocation" -> pos;
            default -> null;
        });
        AnswerJump.attach(ship,true,false);
        assert listeners.isEmpty();
        AnswerJump.attach(ship,false,true);
        var listener=(AnswerJump)listeners.get(0);
        assert !listener.notifyAboutToTakeHullDamage(null,ship,pos,99);
        assert listener.notifyAboutToTakeHullDamage(null,ship,pos,100);
        assert listener.notifyAboutToTakeHullDamage(null,ship,pos,50);
        assert listeners.size()==2;
        var exit=(com.fs.starfarer.api.combat.listeners.AdvanceableListener)listeners.get(1);
        exit.advance(.25f);
        assert pos.y==0;
        exit.advance(.25f);
        assert pos.y==1000000f;
    }
    private interface PickerPanel extends OptionPanelAPI,UIPanelAPI {}

    static TextPanelAPI pickerText(TooltipMakerAPI tooltip,List<String> italics) {
        return stub(TextPanelAPI.class,(k,a)->switch(k) {
            case "beginTooltip" -> tooltip;
            case "addPara" -> stub(LabelAPI.class,(method,args)->{
                if (method.equals("italicize")) italics.add((String)a[0]);
                return null;
            });
            default -> null;
        });
    }

    static BlackBoxDialog picker(Set<Object> buttons) {
        return picker(buttons,new HashSet<>());
    }
    static BlackBoxDialog picker(Set<Object> buttons,Set<Object> directEscape) {
        var rows=new ArrayList<ButtonAPI>();
        var options=stub(PickerPanel.class,(k,a)->{
            if (k.equals("clearOptions")) {
                buttons.clear();
                rows.clear();
                directEscape.clear();
            }
            if (k.equals("getChildrenCopy2")) return rows;
            if (k.equals("addOption")) {
                if ("exit".equals(a[1])) assert "Close/Contain".equals(a[0]);
                buttons.add(a[1]);
                rows.add(stub(ButtonAPI.class,(s,x)->{
                    if (s.equals("setShortcut") && x[0].equals(Keyboard.KEY_ESCAPE)) directEscape.add(a[1]);
                    return null;
                }));
            }
            if (k.equals("setShortcut") && "exit".equals(a[0]))
                assert rows.size()<=9 : "No number key for exit on row "+rows.size();
            return null;
        });
        var field=stub(TextFieldAPI.class,(k,a)->"getText".equals(k)?"":null);
        var tooltip=stub(TooltipMakerAPI.class,(k,a)->"addTextField".equals(k)?field:null);
        var italics=new ArrayList<String>();
        var panel=pickerText(tooltip,italics);
        var pictures=new ArrayList<List<Object>>();
        var visual=stub(VisualPanelAPI.class,(k,a)->{
            if (k.equals("showImagePortion")) pictures.add(List.of(a));
            return null;
        });
        var dialog=stub(InteractionDialogAPI.class,(k,a)->switch(k) {
            case "getTextPanel" -> panel;
            case "getOptionPanel" -> options;
            case "getVisualPanel" -> visual;
            case "hideVisualPanel" -> throw new AssertionError("Picker hid the logo");
            default -> null;
        });
        var ui=new BlackBoxDialog();
        ui.init(dialog);
        assert italics.equals(List.of("< You have been cleared to conduct/undergo/partake. >"));
        assert pictures.equals(List.of(List.of("aero_black_box","logo",480f,300f,0f,0f,480f,300f)));
        return ui;
    }

    static void menus() {
        var before=Map.copyOf(settings);
        var buttons=new HashSet<Object>();
        var directEscape=new HashSet<Object>();
        var ui=picker(buttons,directEscape);
        assert !buttons.contains("more");
        for (var c:Opponents.Category.values())
            assert buttons.contains(c)==(c!=Opponents.Category.TANIA && c!=Opponents.Category.IBB && c!=Opponents.Category.KOL);
        ui.optionSelected("",Opponents.Category.REMNANT);
        ui.optionSelected("","next");
        assert buttons.contains("job/remnant/ten");
        ui.optionSelected("","job/remnant/ten");
        assert buttons.contains("objectives");
        for (var layout:ObjectiveLayout.values()) {
            ui.optionSelected("","objectives");
            assert buttons.containsAll(List.of(ObjectiveLayout.values())) && buttons.size()==10;
            assert directEscape.equals(Set.of("back"));
            ui.optionSelected("",layout);
            assert buttons.contains("start") && buttons.contains("objectives");
        }
        ui.optionSelected("","speed");
        for (int n:List.of(1,2,4,6,8,10)) assert buttons.contains("speed/"+n);
        assert buttons.size()==8 && buttons.contains("higher");
        ui.optionSelected("","higher");
        for (int n:List.of(12,15,20,30)) {
            assert buttons.contains("speed/"+n) && buttons.contains("lower") && buttons.size()==6;
            ui.optionSelected("","speed/"+n);
            assert buttons.contains("start") && settings.equals(before);
            ui.optionSelected("","speed");
        }
        ui.optionSelected("","lower");
        assert buttons.contains("speed/10");
        ui.optionSelected("","back");
        assert buttons.contains("browse");
        ui.optionSelected("","browse");
        ui.optionSelected("","categories");
        ui.optionSelected("",Opponents.Category.DWELLER);
        ui.optionSelected("","job/dweller/high");
        assert !buttons.contains("objectives");
        assert buttons.contains("fleet/preview");
        ui.optionSelected("","fleet/preview");
        assert buttons.contains("fleet/confirm") && buttons.contains("fleet/simulate"):buttons;
        ui.optionSelected("","fleet/confirm");
        assert buttons.contains("fleet/apply");
        ui.optionSelected("","back");
        assert campaignSettings.isEmpty();
        ui.optionSelected("","fleet/preview");
        ui.optionSelected("","fleet/simulate");
        assert buttons.contains("fleet/clear");
        ui.optionSelected("",Opponents.Category.DWELLER);
        ui.optionSelected("","job/dweller/high");
        ui.optionSelected("","start");
        assert BlackBox.batch!=null && BlackBox.batch.context.enemyDeployAll;
        assert BlackBox.batch.objectives==ObjectiveLayout.OFF && !BlackBox.batch.context.forceObjectivesOnMap;
        assert settings.get("combatStepsPerFrame").equals(30f);
        assert settings.get("combatSpeedMult").equals(1f);
        assert BlackBox.batch.speed==30;
        assert BlackBox.batch.selectedPlayer && BlackBox.batch.playerId.equals("dweller/high");
        assert BlackBox.batch.playerTemplates.get(0)!=BlackBox.batch.opponent.get(0);
        assert BlackBox.batch.context.getPlayerFleet()!=BlackBox.batch.playerTemplates.get(0);
        assert campaignSettings.isEmpty();
        assert BlackBox.batch.report.prefix.startsWith("Black Box/");
        assert files.get(BlackBox.batch.report.prefix+"settings.tsv").contains("Picker\tdweller/high");
        assert files.get(BlackBox.batch.report.prefix+"settings.tsv").contains("\t30\t");
        assert settings.get("idleWhileWindowNotVisible").equals(false);
        BlackBox.batch.stopped="Interrupted";
        ui.backFromEngagement(null);
        assert BlackBox.batch==null && settings.equals(before) && buttons.contains("back");
        System.out.println("Both speed pages, 30x activation, reporting and interrupt cleanup passed.");
    }
    static void presets(CampaignFleetAPI original,CampaignFleetAPI enemy) throws Exception {
        var before=Map.copyOf(settings);
        assert BlackBoxSettings.SPEEDS.equals(List.of(1,2,4,6,8,10,12,15,20,30));
        for (int speed:BlackBoxSettings.SPEEDS) {
            BlackBoxSettings.begin(speed);
            assert settings.get("combatStepsPerFrame").equals((float)speed);
            assert settings.get("combatSpeedMult").equals(1f);
            assert settings.get("idleWhileWindowNotVisible").equals(false);
            BlackBoxSettings.restore();
            BlackBoxSettings.restore();
            assert settings.equals(before);
        }
        BlackBoxSettings.begin(30);
        try {
            BlackBoxSettings.begin(31);
            throw new AssertionError("Unexpected speed accepted");
        } catch (IllegalArgumentException expected) {
            assert settings.get("combatStepsPerFrame").equals(30f);
        }
        BlackBoxSettings.begin(10);
        BlackBoxSettings.restore();
        assert settings.equals(before);
        int[] counts={0,8,5,9,6,10,0,0,0,0};
        for(var c:Opponents.Category.values()) if (c!=Opponents.Category.BOUNTIES) {
            var keys=Opponents.find(c,"");
            assert keys.size()==counts[c.ordinal()];
            for(String key:keys) {
                var ctx=new BattleCreationContext(original,FleetGoal.ATTACK,enemy,FleetGoal.ATTACK);
                ctx.objectivesAllowed=true;
                Opponents.configure(key,ctx);
                assert !Opponents.label(key).isBlank();
                if(c==Opponents.Category.THREAT || c==Opponents.Category.DWELLER) {
                    var fleets=VanillaFleets.generate(Opponents.presets.get(key),new Random(27));
                    assert fleets.size()==1;
                    var size=fleets.get(0).getFleetData().getMembersListCopy().size();
                    assert size>0;
                    if (key.equals("threat/solo")) assert size==1;
                    if (key.equals("dweller/extreme")) assert size>=17 && size<=22;
                }
                switch(c) {
                    case THREAT -> { assert ctx.fightToTheLast && ctx.forceObjectivesOnMap && !ctx.aiRetreatAllowed; }
                    case DWELLER -> { assert ctx.enemyDeployAll && !ctx.objectivesAllowed && ctx.fightToTheLast; }
                    case REMNANT -> { assert !ctx.aiRetreatAllowed; }
                    default -> {}
                }
            }
        }
        assert Opponents.find(Opponents.Category.REMNANT,"10 ordo").equals(List.of("remnant/ten"));
        var ten=Opponents.presets.get("remnant/ten");
        assert ten.groups()==10 && ten.budget()==192;
        var templates=new ArrayList<CampaignFleetAPI>();
        for(int i=0;i<ten.groups();i++) {
            var part=fleet(true);
            for(int j=1;j<20;j++) part.getFleetData().addFleetMember(member(variant(),person()));
            templates.add(part);
        }
        var groups=new HashMap<String,Integer>();
        var seen=new HashSet<String>();
        for(int round=0;round<2;round++) {
            var combined=Fleets.side(templates,groups,round);
            var members=combined.getFleetData().getMembersListCopy();
            assert members.size()==200 && groups.size()==200;
            assert members.stream().filter(FleetMemberAPI::isFlagship).count()==1;
            assert members.stream().map(FleetMemberAPI::getFleetCommanderForStats).distinct().count()==10;
            for(var ship:members) {
                assert seen.add(ship.getId());
                assert ship.getCaptain()!=null;
                assert ship.getFleetCommanderForStats()!=templates.get(groups.get(ship.getId())-1).getCommander();
            }
        }
        System.out.println("38 vanilla presets, encounter flags, 2 x 200 ships, 10 commanders, ten speeds and restoration passed.");
    }
    static void checkCopiedCR(CampaignFleetAPI source,float cr,float expected) {
        var tracker=source.getFlagship().getRepairTracker();
        tracker.setCR(cr);
        for (int side=0;side<=1;side++) {
            var copy=Fleets.copy(source,side);
            assert copy.getFlagship().getRepairTracker().getBaseCR()==expected : cr;
            assert tracker.getBaseCR()==cr;
        }
    }

    public static void main(String[] args) throws Exception {
        assert Bounties.desiredFP(100,0.5f,180)==140 && Bounties.desiredFP(100,0.5f,50)==100;
        assert Reports.cell("=1\t2").equals("'=1 2");
        var original=fleet(true);
        BountyTests.run();
        AskoniaTests.run();
        Global.setFactory(stub(FactoryAPI.class,(k,a)->switch(k) {
            case "createPerson" -> AdversaryTests.pilot();
            case "createFleetMember" -> member((ShipVariantAPI)a[1],null);
            default -> null;
        }));
        SwapTests.run();
        DiableCrewTests.run();
        setup(original);
        var source=fleet(true);
        checkCopiedCR(source,100f,1f); // Montressor escorts in Tania 1.5.0
        checkCopiedCR(source,1f,1f);
        checkCopiedCR(source,source.getFlagship().getRepairTracker().getMaxCR(),.7f);
        checkCopiedCR(source,.53f,.53f);
        checkCopiedCR(source,0f,0f);
        checkCopiedCR(source,-.1f,0f);
        jump();
        var enemy=fleet(true);
        presets(original,enemy);
        menus();
        var sector=Global.getSector();
        var normal=new BattleCreationContext(original,FleetGoal.ATTACK,enemy,FleetGoal.ATTACK);
        var campaign=stub(CombatEngineAPI.class,(k,a)->switch(k) {
            case "isInCampaign" -> true;
            case "getContext" -> normal;
            default -> null;
        });
        var mission=stub(CombatEngineAPI.class,(k,a)->switch(k) {
            case "isMission" -> true;
            case "getMissionId" -> "test_mission";
            default -> null;
        });
        var refit=stub(CombatEngineAPI.class,(k,a)->k.equals("isSimulation"));
        assert !FleetObserver.deployAllFor(normal);
        assert !FleetObserver.enabled(sector) && !FleetObserver.shouldObserve(campaign);
        var plugin=new BlackBox();
        plugin.onGameLoad(true);
        plugin.onGameLoad(false);
        assert registered.keySet().equals(Set.of(BlackBox.Hotkey.class,FleetObserver.Toggle.class));
        ((BlackBox.Hotkey)registered.get(BlackBox.Hotkey.class)).processCampaignInputPreCore(List.of(key(Keyboard.KEY_F9)));
        assert dialogs==1 && campaignSettings.isEmpty();
        var b=new Batch("test",3,2,true,false,ObjectiveLayout.RANDOM,original,List.of(enemy),"Test");
        var dialog=stub(InteractionDialogAPI.class,(k,a)->null);
        BlackBox.batch=b;
        var seen=new HashSet<String>();
        for(int i=0;i<3;i++){
            b.launch(dialog);
            var player=b.context.getPlayerFleet();
            assert player!=original && player.getCommander()!=original.getCommander();
            assert player.getFlagship().getCaptain()==player.getCommander();
            assert player.getFlagship().getVariant()!=original.getFlagship().getVariant();
            assert seen.add(player.getFlagship().getId());
            assert b.context.getOtherFleet()!=enemy;
            checkController(b,i==2);
            if (i<2) checkReport(b,i==0);
            else b.exportResult(null,null);
        }
        assert campaignSettings.isEmpty() && !FleetObserver.shouldObserve(campaign);
        var toggle=(FleetObserver.Toggle)registered.get(FleetObserver.Toggle.class);
        for(boolean enabled:new boolean[]{true,false}) {
            toggle.processCampaignInputPreCore(List.of(key(Keyboard.KEY_F8)));
            assert FleetObserver.shouldObserve(campaign)==enabled;
            assert !FleetObserver.shouldObserve(mission);
            assert !FleetObserver.shouldObserve(refit);
            var saved=new HashMap<>(campaignSettings);
            var second=new Batch("test",1,2,false,false,ObjectiveLayout.RANDOM,original,List.of(enemy),"Test");
            BlackBox.batch=second;
            second.launch(dialog);
            checkController(second,true);
            second.exportResult(null,null);
            assert campaignSettings.equals(saved) && FleetObserver.shouldObserve(campaign)==enabled;
        }
        BlackBox.batch=null;
        System.out.println("Observer checks passed. Default off, Shift+F9 when off, saved on/off, manual missions and refit, simulation Deploy All on/off, cancellation.");
        assert b.report.score().contains("50.0%");
        String[] summary=files.get(b.report.prefix+"summary.tsv").split("\\R");
        String[] player=summary[1].split("\t");
        assert player[7].equals("160.0") && player[12].equals("60.0") && player[13].equals("160.0") && player[14].equals("1"):Arrays.toString(player);
        String[] other=summary[2].split("\t");
        assert other[14].equals("1") && other[15].equals("1"):Arrays.toString(other);
        assert files.get(b.report.prefix+"runs.tsv").contains("Interrupted");
        assert files.values().stream().anyMatch(x->x.contains("Firing Ship ID") && x.contains("test1"));
        for (String file:files.values()) {
            if(file.contains("Firing Ship ID")) continue;
            int n=file.split("\\R")[0].split("\t",-1).length;
            for(String line:file.split("\\R")) assert line.split("\t",-1).length==n:line;
        }
        String large="record\tline\r\n".repeat(185000);
        var path=b.report.writeParts("big",large);
        assert path.contains("part003");
        StringBuilder reconstructed=new StringBuilder();
        for(int part=1;part<=3;part++) {
            var fragment=files.get(b.report.prefix+"big_part00"+part+".tsv");
            assert fragment.length()<=900000 && fragment.endsWith("\r\n");
            reconstructed.append(fragment);
        }
        assert reconstructed.toString().equals(large);
        var stats=new Reports.Stats[]{new Reports.Stats(),new Reports.Stats()};
        Reports.includeRows(stats,"a","a\tPlayer\tFleet\tAll\t\t\tDirect launchers\t7\t0\t0\t0\t12.5\t3\t\t\t0");
        assert stats[0].micros==7 && stats[0].airtime==12.5;
        Reports.includeRows(stats,"a","a\tOther\tFleet\tAll\t\t\tDirect launchers\t8\t0\t0\t0\t10\t3\t\t\t0");
        String emp="a\ts\tShip\t%s\tGun\tt\tTarget\t%s\tCRUISER\tEMP_ARC\tThrough shield\t1\t42\t2\t1\t0\t0";
        for (String from:List.of("Player","Enemy","Other")) for (String to:List.of("Player","Enemy","Other"))
            Reports.includeRows(stats,"a",emp.formatted(from,to));
        assert stats[0].micros==7 && stats[1].micros==0;
        for (var side:stats) assert side.pierce==42 && side.weapons==2 && side.engines==1;
        if(args.length>0){
            stats=new Reports.Stats[]{new Reports.Stats(),new Reports.Stats()};
            for(String kind:List.of("Micros","EMP")) Reports.includeRows(stats,"40eeeff5",Files.readString(Path.of(args[0],"DCR_"+kind+"_40eeeff5.data.data")));
            assert stats[0].micros==7058 && stats[1].micros==7394;
            assert stats[0].pierce>=1350 && stats[0].weapons>=11;
            System.out.println("Live DCR input verified. Launches 7058 / 7394, through shield EMP "+stats[0].pierce);
        }
        System.out.println("Black Box checks passed. Two rounds, interruption, speed, deployment, independent copies, DCR reports.");
    }
}
