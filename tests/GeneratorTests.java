package blackbox;

import blackbox.observer.FleetObserver;
import com.fs.starfarer.api.*;
import blackbox.FleetGenerator.*;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.missions.hub.HubMissionWithTriggers.OfficerQuality;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.impl.campaign.fleets.DefaultFleetInflater;
import com.fs.starfarer.api.impl.campaign.fleets.FleetParamsV3;
import com.fs.starfarer.api.impl.campaign.ids.FleetTypes;
import com.fs.starfarer.api.plugins.CreateFleetPlugin;
import org.lwjgl.input.Keyboard;
import java.util.*;
import static blackbox.Tests.*;

final class GeneratorTests {
    private static FactionAPI faction(String name,boolean visible) {
        return faction(name,name,visible);
    }

    private static FactionAPI faction(String id,String name,boolean visible) {
        return stub(FactionAPI.class,(k,a)->switch(k) {
            case "getId" -> id;
            case "getDisplayName" -> name;
            case "getKnownShips" -> name.equals("Empty")?Set.of():Set.of("test");
            case "isPlayerFaction" -> name.equals("Player");
            case "getDoctrine" -> stub(FactionDoctrineAPI.class,(s,x)->s.equals("getOfficerQuality")?(name.equals("Hegemony")?5:1):null);
            case "isShowInIntelTab" -> visible;
            default -> null;
        });
    }

    static void run(CampaignFleetAPI original) throws Exception {
        var sector=Global.getSector();
        var tri=faction(Factions.TRITACHYON,"Tri-Tachyon",true);
        var heg=faction(Factions.HEGEMONY,"Hegemony",true);
        var remnant=faction(Factions.REMNANTS,false);
        var independent=faction(Factions.INDEPENDENT,true);
        var path=faction(Factions.LUDDIC_PATH,true);
        var league=faction(Factions.PERSEAN,true);
        var pirates=faction(Factions.PIRATES,true);
        var diable=faction("diableavionics_id","Diable Avionics",true);
        var adversary=faction("Adversary",true);
        var choices=List.of(diable,tri,heg,pirates,remnant,adversary,league,path,independent,
                faction("Hidden",false),faction("Empty",true),faction("Player",true),
                faction(Factions.THREAT,true),faction(Factions.DWELLER,true),faction(Factions.OMEGA,true),faction(Factions.DERELICT,true));
        var rolls=new ArrayDeque<>(List.of(300,238,220,240,240,90,120));
        var rosters=new ArrayList<CampaignFleetAPI>();
        var requests=new ArrayList<FleetParamsV3>();
        var factory=stub(CreateFleetPlugin.class,(k,a)->{
            if (!k.equals("createFleet")) return null;
            var params=(FleetParamsV3)a[0];
            assert params.ignoreMarketFleetSizeMult && params.withOfficers;
            assert params.getTotalPts()==params.combatPts;
            requests.add(params);
            var fleet=fleet(false);
            var captain=AdversaryTests.pilot();
            captain.getStats().setSkillLevel("helmsmanship",2);
            if (!Boolean.TRUE.equals(params.noCommanderSkills)) captain.getStats().setSkillLevel("coordinated_maneuvers",1);
            if (params.aiCores==OfficerQuality.AI_BETA) captain.setAICoreId("beta_core");
            fleet.setCommander(captain);
            fleet.getFleetData().addFleetMember(member(variant("roll"+rosters.size()),captain,rolls.remove()));
            rosters.add(fleet);
            return fleet;
        });
        var plugins=stub(GenericPluginManagerAPI.class,(k,a)->k.equals("pickPlugin")?factory:null);
        var savedFactory=Global.getFactory();
        Global.setFactory(stub(FactoryAPI.class,(k,a)->switch(k) {
            case "createPerson" -> AdversaryTests.pilot();
            case "createEmptyFleet" -> fleet(false);
            case "createFleetMember" -> member((ShipVariantAPI)a[1],null);
            default -> null;
        }));
        Global.setSector(stub(SectorAPI.class,(k,a)->switch(k) {
            case "getAllFactions" -> choices;
            case "getPlayerFleet" -> original;
            case "getGenericPlugins" -> plugins;
            case "getPersistentData" -> campaignSettings;
            case "getCurrentLocation","addPing" -> throw new AssertionError("Spawned a campaign fleet");
            default -> null;
        }));
        try {
            var buttons=new LinkedHashSet<Object>();
            String[] value={""};
            var screen=new PickerScreen();
            var ui=picker(buttons,new HashSet<>(),value,screen);
            ui.optionSelected("","generate");
            assert List.copyOf(buttons).equals(List.of("generate/search",heg,independent,path,league,pirates,"generate/next","categories"));
            ui.optionSelected("","generate/next");
            assert List.copyOf(buttons).equals(List.of("generate/search",remnant,tri,adversary,diable,"generate/prev","categories"));
            value[0]="AVIONICS_ID";
            ui.optionSelected("","generate/search");
            assert buttons.equals(Set.of("generate/search",diable,"categories"));
            value[0]="hidden";
            ui.optionSelected("","generate/search");
            assert buttons.equals(Set.of("generate/search","categories")) && screen.text().contains("No matches");
            value[0]="";
            ui.optionSelected("","generate/search");
            assert buttons.contains(heg) && buttons.contains("generate/next");
            value[0]=" Tri TACH ";
            ui.optionSelected("","generate/search");
            assert buttons.equals(Set.of("generate/search",tri,"categories"));
            ui.optionSelected("",tri);
            assert "generate/list".equals(screen.escape);
            value[0]="215";
            ui.optionSelected("",screen.escape);
            assert value[0].equals("Tri TACH") && "categories".equals(screen.escape);
            ui.optionSelected("",tri);
            assert value[0].equals("215");
            value[0]="240";
            assert buttons.containsAll(List.of("generate/admiral","generate/quality","generate/officers","generate/roll"));
            assert !buttons.contains("generate/cores") && value[0].equals("240") && requests.isEmpty();
            for (String invalid:List.of("0","1000","3.4","")) {
                value[0]=invalid;
                ui.optionSelected("","generate/roll");
                assert requests.isEmpty() && buttons.contains("generate/roll");
            }
            value[0]="240";
            ui.optionSelected("","generate/quality");
            assert buttons.containsAll(List.of(Quality.values()));
            ui.optionSelected("",Quality.TWO);
            ui.optionSelected("","generate/officers");
            assert buttons.containsAll(List.of(Officers.values()));
            ui.optionSelected("",Officers.MAXIMUM);
            ui.optionSelected("","generate/roll");
            assert rosters.size()==3 && buttons.containsAll(List.of("generate/again","fleet/simulate","fleet/confirm","fleet/battle"));
            assert requests.get(1).combatPts==192;
            for (var p:requests) {
                assert p.factionId.equals(tri.getId()) && p.fleetType.equals(FleetTypes.PATROL_LARGE);
                assert p.qualityOverride==2f && p.averageSMods==2 && p.aiCores==null;
                assert p.maxOfficersToAdd==11 && p.officerNumberBonus==11 && p.noCommanderSkills==null;
            }
            ui.optionSelected("","fleet/confirm");
            assert buttons.contains("fleet/view") && buttons.contains("fleet/apply");
            ui.optionSelected("","fleet/view");
            ui.optionSelected("","fleet/battle");
            assert !buttons.contains("reroll") && buttons.contains("fleet/view");
            assert screen.text().contains("Opponent Tri-Tachyon / 1 ship / 238 DP") : screen.text();
            assert screen.text().contains("Pick the same opponent from Saved fleets.");
            ui.optionSelected("","speed/30");
            ui.optionSelected("","start");
            var batch=BlackBox.batch;
            assert batch.opponent.get(0)==rosters.get(1) && batch.label.contains("238 DP");
            assert !batch.reroll && batch.context.getOtherFleet()!=rosters.get(1);
            batch.stopped="Interrupted";
            ui.backFromEngagement(null);
            assert "back".equals(screen.escape);
            ui.optionSelected("",screen.escape);
            ui.optionSelected("","fleet/view");
            ui.optionSelected("","generate/edit");
            value[0]="777";
            ui.optionSelected("","generate/faction");
            assert value[0].isEmpty() && "generate/edit".equals(screen.escape);
            value[0]="HEG";
            ui.optionSelected("","generate/search");
            ui.optionSelected("",heg);
            assert value[0].equals("777");
            ui.optionSelected("","generate/officers");
            assert screen.text().contains("Current Vanilla maximum") && screen.text().contains("Up to 15 officers");
            ui.optionSelected("",screen.escape);
            ui.optionSelected("","generate/admiral");
            ui.optionSelected("","generate/quality");
            ui.optionSelected("",Quality.THREE);
            assert buttons.contains("fleet/view");
            ui.optionSelected("","fleet/view");
            ui.optionSelected("","generate/again");
            assert rosters.size()==4 && requests.get(3).averageSMods==2 && requests.get(3).combatPts==240;
            assert requests.get(3).noCommanderSkills==null && requests.get(3).factionId.equals(tri.getId());
            ui.optionSelected("","fleet/simulate");
            assert buttons.contains("fleet/clear");
            ui.optionSelected("","generate");
            ui.optionSelected("",heg);
            ui.optionSelected("","generate/admiral");
            ui.optionSelected("","generate/officers");
            ui.optionSelected("",Officers.COMMANDER);
            ui.optionSelected("","generate/roll");
            var p=requests.get(4);
            assert p.factionId.equals(heg.getId()) && p.qualityOverride==2f && p.averageSMods==2;
            assert p.maxOfficersToAdd==0 && p.noCommanderSkills && p.officerNumberBonus==0;
            ui.optionSelected("","fleet/battle");
            assert screen.text().contains("Your side Tri-Tachyon / 1 ship / 240 DP") : screen.text();
            assert screen.text().contains("Opponent Hegemony / 1 ship / 240 DP") : screen.text();
            assert "fleet/view".equals(screen.escape) && buttons.contains("exit");
            ui.optionSelected("",screen.escape);
            assert buttons.contains("fleet/battle") && requests.size()==5;
            ui.optionSelected("","fleet/battle");
            ui.optionSelected("","manual");
            batch=BlackBox.batch;
            assert batch.manual && batch.count==1 && batch.playerTemplates.get(0)==rosters.get(3);
            assert batch.opponent.get(0)==rosters.get(4) && batch.label.equals("Hegemony / 240 DP");
            assert batch.context.getPlayerFleet()!=original && batch.context.getPlayerFleet().getCommander()!=rosters.get(3).getCommander();
            assert batch.context.getPlayerFleet().getFlagship().getVariant().getHullVariantId().equals("roll3");
            assert batch.context.getPlayerFleet().getCommanderStats().getSkillLevel("coordinated_maneuvers")==1;
            assert batch.context.getOtherFleet().getCommanderStats().getSkillLevel("coordinated_maneuvers")==0;
            assert batch.context.getOtherFleet().getCommanderStats().getSkillLevel("helmsmanship")==2;
            checkManual(batch,true);
            ui.backFromEngagement(null);
            assert BlackBox.batch==null && buttons.contains("back");
            checkNoReport(batch);
            ui.optionSelected("","back");
            ui.optionSelected("","fleet/view");
            ui.optionSelected("","generate/edit");
            value[0]="90";
            ui.optionSelected("","generate/quality");
            ui.optionSelected("",Quality.PRISTINE);
            ui.optionSelected("","generate/officers");
            ui.optionSelected("",Officers.MAXIMUM);
            ui.optionSelected("","generate/roll");
            p=requests.get(5);
            assert p.maxOfficersToAdd==15 && p.qualityOverride==2f && p.averageSMods==null && p.combatPts==90;
            var highRoll=new Random() { @Override public double nextDouble() { return 0.999; } };
            float average=DefaultFleetInflater.getAverageDmodsForQuality(p.qualityOverride);
            assert DefaultFleetInflater.getNumDModsToAdd(variant(),0,highRoll)==1;
            assert DefaultFleetInflater.getNumDModsToAdd(variant(),average,highRoll)==0;
            ui.optionSelected("","generate/edit");
            ui.optionSelected("","generate/faction");
            ui.optionSelected("",remnant);
            assert !buttons.contains("generate/quality") && !buttons.contains("generate/officers");
            assert buttons.contains("generate/cores") && buttons.contains("generate/admiral");
            value[0]="120";
            ui.optionSelected("","generate/cores");
            assert buttons.containsAll(List.of(Cores.values()));
            ui.optionSelected("",Cores.BETA);
            ui.optionSelected("","generate/roll");
            p=requests.get(6);
            assert p.factionId.equals(Factions.REMNANTS) && p.aiCores==OfficerQuality.AI_BETA;
            assert p.qualityOverride==1f && p.averageSMods==null && p.maxOfficersToAdd==null && p.noCommanderSkills;
            assert p.combatPts==120 && p.fleetType.equals(FleetTypes.PATROL_MEDIUM);
            ui.optionSelected("","fleet/battle");
            ui.optionSelected("","count");
            ui.optionSelected("",20);
            ui.optionSelected("","start");
            batch=BlackBox.batch;
            assert batch.playerTemplates.get(0)==rosters.get(3) && batch.opponent.get(0)==rosters.get(6);
            checkRepeatedLaunches(batch);
            assert rolls.isEmpty() && requests.size()==7;
            batch.stopped="Interrupted";
            ui.backFromEngagement(null);
            assert files.get(batch.report.output.path()+"Data/batch.tsv").contains("generated/tritachyon/240/TWO/MAXIMUM/doctrine");
            assert files.get(batch.report.output.path()+"Data/fleets.tsv").contains("20\tInterrupted\t\tEnemy");
            assert files.get(batch.report.output.path()+"Data/fleets.tsv").contains("beta_core");
            ui.optionSelected("","back");
            ui.optionSelected("","fleet/view");
            ui.optionSelected("","generate/edit");
            ui.optionSelected("","generate/faction");
            ui.optionSelected("",tri);
            assert value[0].equals("120") && !buttons.contains("generate/cores");
            ui.optionSelected("","generate/quality");
            assert screen.text().contains("Current Pristine");
            ui.optionSelected("",screen.escape);
            ui.optionSelected("","generate/officers");
            assert screen.text().contains("Current Vanilla maximum") && screen.text().contains("Up to 11 officers");
        } finally {
            Global.setFactory(savedFactory);
            Global.setSector(sector);
        }
        System.out.println("Faction filtering, DP targeting, officer limits, quality, admiral skills, 20 generated matchups and manual command passed.");
    }

    private static void checkRepeatedLaunches(Batch batch) throws Exception {
        assert batch.count==20 && !batch.manual && !batch.reroll;
        var dialog=stub(InteractionDialogAPI.class,(k,a)->null);
        var ships=new HashSet<String>();
        for (int i=0;i<batch.count;i++) {
            if (i>0) batch.launch(dialog);
            var left=batch.context.getPlayerFleet();
            var right=batch.context.getOtherFleet();
            assert !batch.context.aiRetreatAllowed;
            assert ships.add(left.getFlagship().getId()) && ships.add(right.getFlagship().getId());
            assert left.getFlagship().getVariant().getHullVariantId().equals("roll3");
            assert right.getFlagship().getVariant().getHullVariantId().equals("roll6");
            assert left.getCommanderStats().getSkillLevel("coordinated_maneuvers")==1;
            assert right.getCommander().getAICoreId().equals("beta_core");
            assert right.getFlagship().getRepairTracker().getBaseCR()==.7f;
            if (i<batch.count-1) {
                batch.attached=true;
                checkReport(batch,true,"generated"+i);
            }
            left.getCommanderStats().setSkillLevel("coordinated_maneuvers",0);
            right.getFlagship().getRepairTracker().setCR(.1f);
            right.getFleetData().removeFleetMember(right.getFlagship());
        }
    }

    static void checkManual(Batch batch,boolean cancel) throws Exception {
        var clock=new MutableStat(1);
        clock.modifyMult("SU_SpeedUpEveryFrame0",6);
        boolean[] paused={true},ended={false};
        var engine=stub(CombatEngineAPI.class,(k,a)->switch(k) {
            case "isInCampaign" -> true;
            case "getContext" -> batch.context;
            case "getTimeMult" -> clock;
            case "getTotalElapsedTime" -> 2800f;
            case "isPaused" -> paused[0];
            case "setPaused" -> paused[0]=(boolean)a[0];
            case "endCombat" -> ended[0]=true;
            default -> null;
        });
        assert !FleetObserver.shouldObserve(engine) && !FleetObserver.deployAllFor(batch.context);
        var controller=new BlackBoxCombat();
        controller.init(engine);
        controller.advance(0,List.of());
        assert paused[0];
        paused[0]=false;
        for (int i=0;i<100;i++) controller.advance(.1f,List.of());
        assert !ended[0] && batch.attached && clock.getModifiedValue()==6;
        checkNoReport(batch);
        if (cancel) {
            var plain=key(Keyboard.KEY_B);
            var strafe=key(Keyboard.KEY_B,"Shift");
            assert !rivalGetsShortcut(engine,plain,strafe);
            assert !ended[0] && !plain.isConsumed() && !strafe.isConsumed();
            var stop=key(Keyboard.KEY_B,"Ctrl");
            assert !rivalGetsShortcut(engine,stop);
            assert stop.isConsumed() && ended[0] && batch.stopped.equals("Interrupted");
        } else {
            checkReport(batch,true);
            assert batch.completed==1 && files.get(batch.report.output.path()+"Data/batch.tsv").strip().endsWith("\tManual");
        }
    }
}
