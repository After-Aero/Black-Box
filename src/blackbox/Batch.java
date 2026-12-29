package blackbox;

import blackbox.observer.ObservedBattle;
import blackbox.dcr.BlackBoxIntel;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.fleet.*;
import com.fs.starfarer.api.impl.campaign.ids.MemFlags;
import data.scripts.combatanalytics.CombatDataExporter;
import data.scripts.combatanalytics.damagedetection.DamageDetector;
import data.scripts.combatanalytics.data.*;
import java.util.*;

final class Batch {
    final String id,label;
    final int count,speed;
    final boolean deploy,reroll;
    final ObjectiveLayout objectives;
    final Reports report;
    final List<CampaignFleetAPI> playerTemplates;
    final String playerId;
    final boolean selectedPlayer;
    final Map<String,Integer> playerGroups=new HashMap<>();
    final Random random=new Random();
    final Map<String,Double> deployed=new HashMap<>();
    final Map<String,Integer> groups=new HashMap<>();
    List<CampaignFleetAPI> opponent;
    BattleCreationContext context;
    int completed;
    long seed,started;
    double wallSeconds;
    String stopped, layout;
    boolean attached;

    Batch(String id,int count,int speed,boolean deploy,boolean reroll,ObjectiveLayout objectives,FleetChoice player) throws Exception {
        this(id,count,speed,deploy,reroll,objectives,
                player==null?List.of(Fleets.copy(Global.getSector().getPlayerFleet(),0)):player.fleets(),
                Opponents.snapshot(id),Opponents.label(id),player==null?PlayerFleetSwap.currentId():player.id(),player!=null);
    }
    Batch(String id,int count,int speed,boolean deploy,boolean reroll,ObjectiveLayout objectives,
          CampaignFleetAPI baseline,List<CampaignFleetAPI> opponent,String label) throws Exception {
        this(id,count,speed,deploy,reroll,objectives,List.of(baseline),opponent,label,null,false);
    }

    Batch(String id,int count,int speed,boolean deploy,boolean reroll,ObjectiveLayout objectives,
          List<CampaignFleetAPI> player,List<CampaignFleetAPI> opponent,String label,String playerId,boolean selected) throws Exception {
        this.id=id;
        this.label=label;
        this.count=count;
        this.speed=speed;
        this.deploy=deploy;
        this.reroll=reroll;
        this.objectives=Opponents.allowsObjectives(id)?objectives:ObjectiveLayout.OFF;
        this.playerTemplates=player;
        this.playerId=playerId;
        this.selectedPlayer=selected;
        this.opponent=opponent;
        report=new Reports(this);
    }

    void launch(InteractionDialogAPI dialog) throws Exception {
        if (completed>0 && reroll) opponent=Opponents.snapshot(id);
        var player=Fleets.side(playerTemplates,playerGroups,0);
        var enemy=Fleets.side(opponent,groups,1);
        for (var fleet:List.of(player,enemy)) {
            if (fleet==Global.getSector().getPlayerFleet() || fleet.getBattle()!=null)
                throw new IllegalStateException("Expected a disposable fleet");
            if (fleet.getFleetData().getCombatReadyMembersListCopy().stream().noneMatch(m -> m.canBeDeployedForCombat() && !m.isFighterWing()))
                throw new IllegalStateException("No deployable ships in "+fleet.getName());
        }
        deployed.clear();
        attached=false;
        layout="";
        seed=random.nextLong();
        enemy.getMemoryWithoutUpdate().set(MemFlags.SALVAGE_SEED,seed);
        context=new ObservedBattle(player,enemy,deploy);
        context.setPlayerCommandPoints((int)player.getCommanderStats().getCommandPoints().getModifiedValue());
        context.objectivesAllowed=objectives!=ObjectiveLayout.OFF;
        context.forceObjectivesOnMap=objectives.fixed();
        Opponents.configure(id,context);
        if (context.fightToTheLast) context.aiRetreatAllowed=false;
        report.manifest(this);
        Global.getLogger(BlackBox.class).info("Launching "+report.prefix+" "+id+" "+(completed+1)+"/"+count);
        started=System.nanoTime();
        dialog.startBattle(context);
    }

    void returned(EngagementResultAPI result) throws Exception {
        wallSeconds=(System.nanoTime()-started)*1e-9;
        // Stop at DCR's damage records. The campaign listener would apply the outcome to the save.
        exportResult(result, DamageDetector.complete());
    }

    void exportResult(EngagementResultAPI result, data.scripts.combatanalytics.damagedetection.DamageDetectorResult raw) throws Exception {
        if (stopped!=null) {
            report.incomplete(this,stopped);
            return;
        }
        if (!attached || result==null || raw==null || raw.damages==null || raw.combatId==null)
            throw new IllegalStateException("Missing combat or DCR data. Batch halted before the next fight.");
        Map<String,Ship> ships=new LinkedHashMap<>();
        for (Damage d:raw.damages) {
            for (Ship ship:List.of(d.firingShip,d.targetShip))
                if (ship.hullSize.ordinal()>ShipAPI.HullSize.FIGHTER.ordinal()) ships.put(ship.id,ship);
        }
        boolean won=result.didPlayerWin();
        var enemy=context.getOtherFleet();
        recordSide(ships,context.getPlayerFleet(),won?result.getWinnerResult():result.getLoserResult(),0);
        recordSide(ships,enemy,won?result.getLoserResult():result.getWinnerResult(),1);
        var combat=new CombatResult(raw.combatId,enemy.getFaction().getDisplayNameLong(),enemy.getName(),
                System.currentTimeMillis(),raw.damages,raw.combatDurationSeconds,CombatGoal.BATTLE,new ArrayList<>(ships.values()));
        String path;
        try {
            path=CombatDataExporter.export(List.of(combat)).location;
        } catch (IllegalStateException tooLarge) {
            String tsv=data.scripts.combatanalytics.BlackBoxTsv.format(combat);
            if (tsv.length()<=1048576) throw tooLarge;
            path=report.writeParts((completed+1)+"_DCR",tsv);
        }
        report.complete(this,combat,won,path);
        completed++;
        context=null;
        try {
            BlackBoxIntel.publish(enemy.getFaction(),combat,label,completed,count,won);
        } catch (RuntimeException | LinkageError error) {
            // The files are already on disk. Keep the batch running if the Intel entry fails.
            Global.getLogger(BlackBox.class).warn("Could not display fight "+combat.combatId+" in Intel",error);
        }
    }

    private void recordSide(Map<String,Ship> out, CampaignFleetAPI fleet, EngagementResultForFleetAPI side, int owner) {
        Map<String,ShipAPI> models=new HashMap<>();
        for (var d:side.getAllEverDeployedCopy()) {
            if (d.isFighterWing()) continue;
            var ship=d.getShip();
            if (ship!=null && ship.getFleetMember()!=null) models.put(ship.getFleetMember().getId(),ship);
        }
        // Reinforcements like the First Relay can join without entering the campaign roster.
        var roster=new LinkedHashMap<String,FleetMemberAPI>();
        var destroyed=side.getDestroyed();
        var disabled=side.getDisabled();
        var retreated=side.getRetreated();
        var fielded=side.getDeployed();
        for (var members:List.of(fleet.getFleetData().getMembersListCopy(),fielded,destroyed,disabled,retreated))
            for (var m:members) roster.putIfAbsent(m.getId(),m);
        for (var m:roster.values()) {
            if (m.isFighterWing()) continue;
            ShipAPI model=models.get(m.getId());
            var ship=out.computeIfAbsent(m.getId(),k->model==null?new Ship(m,k):new Ship(model));
            ship.owner=owner;
            ShipStatus status=destroyed.contains(m)?ShipStatus.DESTROYED:
                    disabled.contains(m)?ShipStatus.DISABLED:
                    retreated.contains(m)?ShipStatus.RETREATED:
                    model!=null || fielded.contains(m) || deployed.containsKey(m.getId())?ShipStatus.OK:ShipStatus.NOT_FIELDED;
            float hp=model!=null?model.getHitpoints():ship.maxHp*m.getStatus().getHullFraction();
            ship.setFleetMemberData(m.getCaptain(),Math.round(m.getDeploymentPointsCost()),status,Math.max(0,hp));
        }
    }
}
