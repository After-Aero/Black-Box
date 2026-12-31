package blackbox;

import blackbox.observer.FleetObserver;

import com.fs.starfarer.api.*;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.characters.*;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.fleet.*;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.mission.MissionDefinitionAPI;
import com.fs.starfarer.api.ui.*;
import data.scripts.combatanalytics.data.*;
import java.lang.reflect.Proxy;
import java.nio.file.*;
import java.util.*;
import java.util.function.BiFunction;
import org.lwjgl.input.Keyboard;
import org.lwjgl.util.vector.Vector2f;
import patchlib.api.context.MethodCallContext;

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
    static InputEventAPI key(int code,String... modifiers) {
        var held=Set.of(modifiers);
        boolean[] consumed={false};
        return stub(InputEventAPI.class,(k,a)->switch(k) {
            case "isKeyDownEvent" -> true;
            case "isShiftDown" -> held.contains("Shift");
            case "isCtrlDown" -> held.contains("Ctrl");
            case "isAltDown" -> held.contains("Alt");
            case "isRepeat" -> held.contains("Repeat");
            case "consume" -> { consumed[0]=true; yield null; }
            case "isConsumed" -> consumed[0];
            case "getEventValue" -> code;
            default -> null;
        });
    }
    static final Map<String,String> files=new HashMap<>();
    static boolean readOnlyMods;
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
        return member(v,c,0);
    }
    static FleetMemberAPI member(ShipVariantAPI v,PersonAPI c,float dp){
        ShipVariantAPI[] fit={v};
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
            case "getVariant" -> fit[0];
            case "setVariant" -> fit[0]=(ShipVariantAPI)a[0];
            case "getDeploymentPointsCost" -> dp;
            case "getId" -> id;
            case "setFleetCommanderForStats" -> admiral[0]=(PersonAPI)a[0];
            case "getFleetCommanderForStats" -> admiral[0];
            case "getCaptain" -> captain[0];
            case "setCaptain" -> captain[0]=(PersonAPI)a[0];
            case "getRepairTracker" -> tracker;
            case "getStatus" -> stub(FleetMemberStatusAPI.class,(s,x)->switch(s){ case "getNumStatuses" -> 1; case "getHullFraction" -> 1f; default -> null; });
            case "getHullId" -> "test_hull";
            case "getHullSpec" -> stub(ShipHullSpecAPI.class,(s,x)->switch(s) {
                case "getHullName" -> "Vapor";
                case "getHullId" -> "test_hull";
                case "getHullSize" -> ShipAPI.HullSize.FRIGATE;
                case "getHitpoints" -> 100f;
                default -> null;
            });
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
            case "isAlive" -> true;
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
    static java.io.InputStream asset(String name) {
        try { return Files.newInputStream(Path.of(name)); }
        catch (java.io.IOException error) { throw new java.io.UncheckedIOException(error); }
    }
    static void setup(CampaignFleetAPI original) {
        setup(original,Set.of());
    }
    static void setup(CampaignFleetAPI original,Set<String> mods) {
        var listeners=stub(com.fs.starfarer.api.campaign.listeners.ListenerManagerAPI.class,(k,a)->null);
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
            case "getInt" -> "officerAIMax".equals(a[0])?10:0;
            case "getFloat" -> switch ((String)a[0]) {
                case "officerAIMaxMercsMult" -> 1f;
                case "qualityPerDMod" -> 0.2f;
                default -> settings.get(a[0]);
            };
            case "getBoolean" -> settings.get(a[0]);
            case "setBoolean","setFloat" -> settings.put((String)a[0],a[1]);
            case "getBattleSize" -> 400;
            case "openStream" -> asset((String)a[0]);
            case "getModManager" -> stub(ModManagerAPI.class,(s,x)->s.equals("isModEnabled") ? mods.contains(x[0]) : null);
            case "writeTextFileToCommon" -> {
                if (readOnlyMods && ((String)a[0]).startsWith(ExportFiles.REPORTS)) throw new SecurityException("Read-only mods");
                yield files.put((String)a[0],(String)a[1]);
            }
            case "fileExistsInCommon" -> files.containsKey(a[0]) || files.keySet().stream().anyMatch(f->f.startsWith(a[0]+"/"));
            case "readTextFileFromCommon" -> files.get(a[0]);
            default -> null;
        }));
    }
    static boolean rivalGetsShortcut(CombatEngineAPI engine,InputEventAPI... input) {
        var plugins=new ArrayList<EveryFrameCombatPlugin>();
        var mission=stub(MissionDefinitionAPI.class,(k,a)->{
            if (k.equals("addPlugin")) plugins.add((EveryFrameCombatPlugin)a[0]);
            return null;
        });
        boolean[] taken={false};
        var rival=new BaseEveryFrameCombatPlugin() {
            @Override public void processInputPreCoreControls(float amount,List<InputEventAPI> events) {
                for (var event:events) if (!event.isConsumed() && event.isKeyDownEvent() && event.isCtrlDown()
                        && (event.getEventValue()==Keyboard.KEY_A || event.getEventValue()==Keyboard.KEY_B)) {
                    taken[0]=true;
                    event.consume();
                }
            }
        };
        ShortcutPatch.beforeBattleSetup(stub(MethodCallContext.class,(k,a)->{
            if (k.equals("getCallArg")) return (int)a[0]==0 ? engine.getContext() : mission;
            if (k.equals("call")) mission.addPlugin(rival);
            return null;
        }));
        assert plugins.contains(rival);
        for (var plugin:plugins) {
            plugin.init(engine);
            plugin.processInputPreCoreControls(0,List.of(input));
        }
        return taken[0];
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
        if (cancel) {
            var stop=key(Keyboard.KEY_B,"Ctrl");
            assert !rivalGetsShortcut(engine,stop);
            assert stop.isConsumed() && "Interrupted".equals(b.stopped);
        }
        assert end[0]==cancel;
    }
    static void checkNoReport(Batch b) {
        assert files.keySet().stream().noneMatch(path->path.startsWith(b.report.output.path())):b.report.output.path();
    }
    static void checkReport(Batch b,boolean won) throws Exception {
        checkReport(b,won,(b.manual?"manual":"test")+b.completed);
    }
    static void checkReport(Batch b,boolean won,String id) throws Exception {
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
            var detail=files.get(b.report.output.path()+"Data/ships.tsv");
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

    static final class PickerScreen {
        Object escape;
        final List<String> lines=new ArrayList<>();
        String text() { return String.join("\n",lines).replaceAll(" +"," "); }
    }

    static TextPanelAPI pickerText(TooltipMakerAPI tooltip,List<String> italics) {
        return pickerText(tooltip,italics,new PickerScreen());
    }

    static TextPanelAPI pickerText(TooltipMakerAPI tooltip,List<String> italics,PickerScreen screen) {
        return stub(TextPanelAPI.class,(k,a)->switch(k) {
            case "beginTooltip" -> tooltip;
            case "clear" -> { screen.lines.clear(); yield null; }
            case "addPara" -> {
                screen.lines.add((String)a[0]);
                yield stub(LabelAPI.class,(method,args)->{
                    if (method.equals("italicize")) italics.add((String)a[0]);
                    return null;
                });
            }
            default -> null;
        });
    }

    static BlackBoxDialog picker(Set<Object> buttons) {
        return picker(buttons,new HashSet<>());
    }
    static BlackBoxDialog picker(Set<Object> buttons,Set<Object> directEscape) {
        return picker(buttons,directEscape,new String[]{""});
    }
    static BlackBoxDialog picker(Set<Object> buttons,Set<Object> directEscape,String[] value) {
        return picker(buttons,directEscape,value,new PickerScreen());
    }
    static BlackBoxDialog picker(Set<Object> buttons,Set<Object> directEscape,String[] value,PickerScreen screen) {
        var rows=new ArrayList<ButtonAPI>();
        var options=stub(PickerPanel.class,(k,a)->{
            if (k.equals("clearOptions")) {
                buttons.clear();
                rows.clear();
                directEscape.clear();
                screen.escape=null;
            }
            if (k.equals("getChildrenCopy2")) return rows;
            if (k.equals("addOption")) {
                if (a[1]==Opponents.Category.VANILLA) assert "Vanilla faction presets...".equals(a[0]);
                if ("special".equals(a[1]))
                    assert (buttons.contains("search")?"Back to Remnant, Threat and Dwellers":"Remnant, Threat and Dwellers...").equals(a[0]);
                if ("more".equals(a[1]))
                    assert (buttons.contains("search")?"Back to Modded encounters":"Modded encounters...").equals(a[0]);
                if ("categories".equals(a[1]) && buttons.contains("search")) assert "Back to categories".equals(a[0]);
                if ("count".equals(a[1])) assert a[0].toString().matches("AI battles +[1-9][0-9]*");
                if ("exit".equals(a[1])) assert "Close/Contain".equals(a[0]);
                if ("fleet/battle".equals(a[1])) assert "Use as opponent...".equals(a[0]);
                if ("fleet/simulate".equals(a[1])) assert "Use as my side".equals(a[0]);
                if ("fleet/confirm".equals(a[1])) assert "Replace my campaign fleet...".equals(a[0]);
                if ("fleet/clear".equals(a[1])) assert "Use my campaign fleet".equals(a[0]);
                if (a[1] instanceof String id && id.startsWith("job/saved/"))
                    assert a[0].toString().endsWith(" [Imported]")==id.startsWith("job/saved/imported/"):a[0];
                buttons.add(a[1]);
                rows.add(stub(ButtonAPI.class,(s,x)->{
                    if (s.equals("setShortcut") && x[0].equals(Keyboard.KEY_ESCAPE)) {
                        directEscape.add(a[1]);
                        screen.escape=a[1];
                    }
                    return null;
                }));
            }
            if (k.equals("setShortcut") && a[1].equals(Keyboard.KEY_ESCAPE)) {
                assert rows.size()<=9 : "No number key for "+a[0]+" on row "+rows.size();
                screen.escape=a[0];
            }
            return null;
        });
        var field=stub(TextFieldAPI.class,(k,a)->switch(k) {
            case "setText" -> value[0]=(String)a[0];
            case "getText" -> value[0];
            default -> null;
        });
        var tooltip=stub(TooltipMakerAPI.class,(k,a)->"addTextField".equals(k)?field:null);
        var italics=new ArrayList<String>();
        var panel=pickerText(tooltip,italics,screen);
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
        boolean cleared=com.fs.starfarer.api.impl.SharedSettings.optBoolean("aero_black_box.cleared",false);
        ui.init(dialog);
        assert italics.size()==1 && !italics.get(0).isBlank();
        if (!cleared) assert italics.get(0).equals("< you have been cleared to conduct/undergo/partake. >");
        assert pictures.equals(List.of(List.of("aero_black_box","logo",480f,300f,0f,0f,480f,300f)));
        return ui;
    }

    static void menus() throws Exception {
        var lead=fleet(false);
        lead.getFleetData().addFleetMember(member(variant(),null,30));
        lead.getFleetData().addFleetMember(stub(FleetMemberAPI.class,(k,a)->switch(k) {
            case "isFighterWing" -> true;
            case "getDeploymentPointsCost" -> 100f;
            default -> null;
        }));
        var escorts=fleet(false);
        escorts.getFleetData().addFleetMember(member(variant(),null,15));
        var shuttle=stub(ShipVariantAPI.class,(k,a)->k.equals("hasHullMod") && a[0].equals("FT_commandershuttle"));
        escorts.getFleetData().addFleetMember(member(shuttle,null,7));
        assert FleetChoice.summary(List.of(lead,escorts),true).matches("2 ships +/ +45 DP +/ +0 captains");
        var before=Map.copyOf(settings);
        var buttons=new LinkedHashSet<Object>();
        var directEscape=new HashSet<Object>();
        var screen=new PickerScreen();
        String[] query={""};
        var ui=picker(buttons,directEscape,query,screen);
        assert "exit".equals(screen.escape);
        assert screen.text().contains("take into the campaign for refitting.") && !screen.text().contains("Choose Use as my side");
        assert screen.text().contains("saves an enhanced DCR report to disk and updates the batch summary.");
        assert screen.text().contains("last 5 batches across campaigns and your last 20 fights until you load a save.");
        assert buttons.equals(Set.of("generate",Opponents.Category.VANILLA,"special",
                Opponents.Category.BOUNTIES,Opponents.Category.SAVED,"export/open","exit"));
        ui.optionSelected("",Opponents.Category.VANILLA);
        var presets=new LinkedHashSet<Object>();
        for (int page=0;page<4;page++) {
            if (page>0) ui.optionSelected("","next");
            for (var button:buttons) if (button.toString().startsWith("job/")) presets.add(button);
            assert buttons.contains("next")==(page<3);
        }
        assert presets.size()==16 && presets.containsAll(List.of("job/defense/caden","job/patrol/knights","job/askonia/mercenary"));
        query[0]="Hegemony";
        ui.optionSelected("","search");
        assert buttons.equals(Set.of("search","job/defense/hegemony","job/patrol/hegemony","categories"));
        ui.optionSelected("","categories");
        ui.optionSelected("","special");
        assert List.copyOf(buttons).equals(List.of(Opponents.Category.REMNANT,Opponents.Category.THREAT,Opponents.Category.DWELLER,"categories"));
        ui.optionSelected("",Opponents.Category.REMNANT);
        assert buttons.contains("special");
        ui.optionSelected("","next");
        assert buttons.contains("job/remnant/ten");
        ui.optionSelected("","special");
        ui.optionSelected("",Opponents.Category.THREAT);
        ui.optionSelected("","next");
        ui.optionSelected("","job/threat/max");
        assert buttons.containsAll(List.of("fleet/battle","fleet/confirm","fleet/simulate","fleet/again","browse")):buttons;
        assert !buttons.contains("start");
        ui.optionSelected("","fleet/battle");
        assert buttons.size()==9 && buttons.contains("objectives") && directEscape.isEmpty();
        assert "fleet/view".equals(screen.escape);
        assert screen.text().contains("Your side Campaign fleet / A\tB / 1 ship / ") : screen.text();
        ui.optionSelected("","count");
        assert directEscape.equals(Set.of("back"));
        ui.optionSelected("",screen.escape);
        assert buttons.contains("start");
        for (var layout:ObjectiveLayout.values()) {
            ui.optionSelected("","objectives");
            assert screen.text().contains("Use the same saved opponent and fixed layout for both batches.");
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
        assert buttons.contains("fleet/view");
        ui.optionSelected("","fleet/view");
        assert buttons.contains("browse");
        ui.optionSelected("","browse");
        assert buttons.contains("job/threat/max") && buttons.contains("prev");
        ui.optionSelected("","special");
        assert buttons.contains(Opponents.Category.DWELLER);
        ui.optionSelected("",Opponents.Category.DWELLER);
        ui.optionSelected("","job/dweller/high");
        assert !buttons.contains("objectives");
        assert buttons.contains("fleet/battle");
        assert buttons.contains("fleet/confirm") && buttons.contains("fleet/simulate"):buttons;
        ui.optionSelected("","fleet/confirm");
        assert buttons.contains("fleet/apply") && buttons.contains("fleet/view");
        ui.optionSelected("","fleet/view");
        assert campaignSettings.isEmpty() && buttons.contains("fleet/simulate");
        ui.optionSelected("","fleet/simulate");
        assert buttons.contains("fleet/clear");
        ui.optionSelected("","special");
        ui.optionSelected("",Opponents.Category.DWELLER);
        ui.optionSelected("","job/dweller/high");
        ui.optionSelected("","fleet/battle");
        assert buttons.contains("manual") && !buttons.contains("objectives");
        ui.optionSelected("","manual");
        var manual=BlackBox.batch;
        assert manual.manual && manual.selectedPlayer && manual.count==1 && !manual.deploy;
        assert manual.context.enemyDeployAll && manual.speed==3 && settings.equals(before);
        manual.stopped="Interrupted";
        ui.backFromEngagement(null);
        assert BlackBox.batch==null && buttons.contains("back");
        assert screen.text().contains("No battles completed") && !screen.text().contains("saves/common/") && !screen.text().contains("mods/Black Box Files/");
        checkNoReport(manual);
        ui.optionSelected("","back");
        ui.optionSelected("","start");
        assert BlackBox.batch!=null && BlackBox.batch.context.enemyDeployAll && !BlackBox.batch.manual;
        assert BlackBox.batch.count==10 && BlackBox.batch.deploy;
        assert BlackBox.batch.opponent==manual.opponent && BlackBox.batch.playerTemplates==manual.playerTemplates;
        assert BlackBox.batch.objectives==ObjectiveLayout.OFF && !BlackBox.batch.context.forceObjectivesOnMap;
        assert settings.get("combatStepsPerFrame").equals(30f);
        assert settings.get("combatSpeedMult").equals(1f);
        assert BlackBox.batch.speed==30;
        assert BlackBox.batch.selectedPlayer && BlackBox.batch.playerId.equals("dweller/high");
        assert BlackBox.batch.playerTemplates.get(0)!=BlackBox.batch.opponent.get(0);
        assert BlackBox.batch.context.getPlayerFleet()!=BlackBox.batch.playerTemplates.get(0);
        assert campaignSettings.isEmpty();
        var pending=BlackBox.batch;
        assert pending.report.output.path().startsWith("Black Box Files/Battle Reports/");
        checkNoReport(pending);
        assert settings.get("idleWhileWindowNotVisible").equals(false);
        BlackBox.batch.stopped="Interrupted";
        ui.backFromEngagement(null);
        assert BlackBox.batch==null && settings.equals(before) && buttons.contains("back");
        assert screen.text().contains("No battles completed") && !screen.text().contains("saves/common/") && !screen.text().contains("mods/Black Box Files/");
        checkNoReport(pending);
        ui.optionSelected("",screen.escape);
        ui.optionSelected("","start");
        var saved=BlackBox.batch;
        saved.attached=true;
        checkReport(saved,true,"picker");
        assert files.get(saved.report.output.path()+"Data/batch.tsv").contains("Picker\tdweller/high");
        assert files.get(saved.report.output.path()+"Data/batch.tsv").contains("\t30\t");
        ui.optionSelected("","stop");
        assert files.containsKey(saved.report.output.path()+"Report.html") && screen.text().contains("Open Report.html");
        assert screen.text().contains("mods/"+saved.report.output.path()):screen.text();
        assert "back".equals(screen.escape) && buttons.contains("categories");
        ui.optionSelected("","categories");
        assert buttons.contains("generate") && buttons.contains("fleet/clear");
        assert screen.lines.get(screen.lines.size()-1).matches("< .+ >") : screen.lines;
        assert screen.lines.stream().filter(s->s.startsWith("< ")).count()==1;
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
        var counts=Map.of(Opponents.Category.THREAT,8,Opponents.Category.DWELLER,5,
                Opponents.Category.REMNANT,9,Opponents.Category.VANILLA,16);
        for(var c:Opponents.Category.values()) if (c!=Opponents.Category.BOUNTIES) {
            var keys=Opponents.find(c,"");
            assert keys.size()==counts.getOrDefault(c,0):c;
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
            case "createEmptyFleet" -> fleet(false);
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
        checkCopiedCR(source,.85f,.85f);
        checkCopiedCR(source,source.getFlagship().getRepairTracker().getMaxCR(),.7f);
        checkCopiedCR(source,.53f,.53f);
        checkCopiedCR(source,0f,0f);
        checkCopiedCR(source,-.1f,0f);
        jump();
        var enemy=fleet(true);
        presets(original,enemy);
        menus();
        GeneratorTests.run(original);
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
        CampaignHistoryTests.run();
        var others=List.of(key(Keyboard.KEY_B),key(Keyboard.KEY_B,"Shift"),key(Keyboard.KEY_F9,"Shift"),
                key(Keyboard.KEY_B,"Ctrl","Shift"),key(Keyboard.KEY_B,"Ctrl","Alt"),key(Keyboard.KEY_B,"Ctrl","Repeat"),
                key(Keyboard.KEY_A),key(Keyboard.KEY_A,"Shift"),key(Keyboard.KEY_F8,"Shift"),
                key(Keyboard.KEY_A,"Ctrl","Shift"),key(Keyboard.KEY_A,"Ctrl","Alt"),key(Keyboard.KEY_A,"Ctrl","Repeat"));
        ShortcutPatch.campaignInput(others);
        assert dialogs==0 && others.stream().noneMatch(InputEventAPI::isConsumed);
        var open=key(Keyboard.KEY_B,"Ctrl");
        var events=new ArrayList<>(others);
        events.add(1,open);
        ShortcutPatch.campaignInput(events);
        assert events.equals(others);
        assert open.isConsumed();
        assert dialogs==1 && campaignSettings.isEmpty();
        assert rivalGetsShortcut(campaign,key(Keyboard.KEY_B,"Ctrl"));
        var opponent=new FleetChoice("test","Test",List.of(enemy),"");
        var b=new Batch(opponent,3,2,true,false,ObjectiveLayout.RANDOM,null,false);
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
        assert files.values().stream().anyMatch(x->x.contains("Firing Ship ID") && x.contains("test1"));
        assert campaignSettings.isEmpty() && !FleetObserver.shouldObserve(campaign);
        for(boolean enabled:new boolean[]{true,false}) {
            var admiral=key(Keyboard.KEY_A,"Ctrl");
            events.add(1,admiral);
            ShortcutPatch.campaignInput(events);
            assert admiral.isConsumed() && events.equals(others) && dialogs==1;
            ShortcutPatch.campaignInput(List.of(admiral));
            assert FleetObserver.enabled(sector)==enabled;
            var screen=new PickerScreen();
            picker(new HashSet<>(),new HashSet<>(),new String[]{""},screen);
            assert screen.text().contains("Campaign Admiral AI is on")==enabled;
            assert screen.text().contains("Ctrl + A")==enabled;
            assert FleetObserver.shouldObserve(campaign)==enabled;
            assert !FleetObserver.shouldObserve(mission);
            assert !FleetObserver.shouldObserve(refit);
            var saved=new HashMap<>(campaignSettings);
            var second=new Batch(opponent,1,2,false,false,ObjectiveLayout.RANDOM,null,false);
            BlackBox.batch=second;
            second.launch(dialog);
            var combat=stub(CombatEngineAPI.class,(k,a)->k.equals("getContext")?second.context:null);
            assert rivalGetsShortcut(combat,key(Keyboard.KEY_A,"Ctrl"));
            assert second.stopped==null;
            checkController(second,true);
            second.exportResult(null,null);
            var manual=new Batch(opponent,20,30,true,true,ObjectiveLayout.RANDOM,null,true);
            BlackBox.batch=manual;
            manual.launch(dialog);
            assert manual.count==1 && !manual.reroll && !manual.deploy;
            assert manual.context.getPlayerFleet()!=original && manual.context.getOtherFleet()!=enemy;
            GeneratorTests.checkManual(manual,false);
            assert campaignSettings.equals(saved) && FleetObserver.shouldObserve(campaign)==enabled;
        }
        BlackBox.batch=null;
        System.out.println("Observer checks passed. Default off, Ctrl+B when off, saved on/off, manual missions and refit, simulation Deploy All on/off, cancellation.");
        assert b.report.score().contains("50.0%");
        String[] summary=files.get(b.report.output.path()+"Data/batch.tsv").split("\\R");
        String[] player=summary[1].split("\t");
        assert player[7].equals("160.0") && player[12].equals("60.0") && player[13].equals("160.0") && player[14].equals("1"):Arrays.toString(player);
        String[] other=summary[2].split("\t");
        assert other[14].equals("1") && other[15].equals("1"):Arrays.toString(other);
        assert files.get(b.report.output.path()+"Data/runs.tsv").contains("Interrupted");
        for (var entry:files.entrySet()) {
            if (!entry.getKey().contains("/Data/")) continue;
            String file=entry.getValue();
            int n=file.split("\\R")[0].split("\t",-1).length;
            for(String line:file.split("\\R")) assert line.split("\t",-1).length==n:line;
        }
        String large="record\tline\r\n".repeat(185000);
        var parts=ExportFiles.reports(1234,"Split");
        var path=parts.writeParts("parts/big",large);
        assert path.contains("part003");
        StringBuilder reconstructed=new StringBuilder();
        for(int part=1;part<=3;part++) {
            var fragment=files.get(parts.path()+"parts/big_part00"+part+".tsv");
            assert fragment.length()<=900000 && fragment.endsWith("\r\n");
            reconstructed.append(fragment);
        }
        assert reconstructed.toString().equals(large);
        AggregateTests.run(summary,files.get(b.report.output.path()+"Data/runs.tsv"));
        ReportTests.run(b,dialog);
        CollectorTests.run(dialog);
        WriteFailureTests.run(dialog);
        if(args.length>0){
            var stats=new FleetStats[]{new FleetStats(),new FleetStats()};
            for(String kind:List.of("Micros","EMP")) Reports.includeRows(stats,"40eeeff5",Files.readString(Path.of(args[0],"DCR_"+kind+"_40eeeff5.data.data")));
            assert stats[0].missiles.direct==7058 && stats[1].missiles.direct==7394;
            assert stats[0].pierce>=1350 && stats[0].weapons>=11;
            System.out.println("Live DCR input verified. Launches 7058 / 7394, through shield EMP "+stats[0].pierce);
        }
        System.out.println("Black Box checks passed. Two rounds, interruption, speed, deployment, independent copies, DCR reports.");
    }
}
