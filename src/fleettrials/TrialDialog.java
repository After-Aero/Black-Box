package fleettrials;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.combat.EngagementResultAPI;
import com.fs.starfarer.api.ui.TextFieldAPI;
import java.awt.Color;
import java.util.*;
import org.lwjgl.input.Keyboard;
import org.magiclib.bounty.MagicBountyLoader;

final class TrialDialog implements InteractionDialogPlugin {
    private static final Color GOLD=new Color(255,195,103);
    private static final int PAGE=5;
    private InteractionDialogAPI dialog;
    private OptionPanelAPI options;
    private TextPanelAPI text;
    private String query="",id;
    private TextFieldAPI field;
    private int page, count=10, speed=2;
    private boolean deploy=true, reroll, objectives=true;
    private Batch batch;
    private FleetExport export;
    private FleetChoice player,preview;
    private String exportTitle="";
    private int seatPage;
    private long countdown=-1;
    private Opponents.Category category;

    public void init(InteractionDialogAPI d) {
        dialog=d;
        text=d.getTextPanel();
        options=d.getOptionPanel();
        dialog.hideVisualPanel();
        categories();
    }
    private void categories() {
        export=null;
        preview=null;
        screen("Fleet selection");
        text.addPara("Your side     /     "+playerLabel(),GOLD);
        text.addPara("Choose a fleet to fight or copy.");
        for(var c:Opponents.Category.values()) {
            if (c==Opponents.Category.TANIA && !Tania.enabled()) continue;
            options.addOption(c.label,c);
        }
        if (player!=null) options.addOption("Use campaign fleet again","fleet/clear");
        if (PlayerFleetSwap.current()!=null) options.addOption("Restore original fleet and skills","fleet/restore");
        options.addOption(player==null?"Export current fleet":"Export campaign fleet","export/open",GOLD,"Export ships and officers from your campaign.");
        exit("Close");
    }
    private void screen(String title) {
        field=null;
        options.clearOptions();
        text.clear();
        text.addPara("THE TRIALS     /     "+title,GOLD);
    }
    private void exit(String title) {
        options.addOption(title,"exit");
        options.setShortcut("exit",Keyboard.KEY_ESCAPE,false,false,false,true);
    }
    private void exportMenu() {
        screen("Export current fleet");
        text.addPara(export.ships.size()+" active ships     /     "+export.mothballed+" mothballed ships excluded");
        if (export.ships.isEmpty()) {
            text.addPara("No active ships to export.",GOLD);
        } else {
            text.addPara("Fleet name");
            field=text.beginTooltip().addTextField(320,5);
            field.setText(exportTitle);
            text.addTooltip();
            text.addPara("Variants only exports each active ship and its modules.");
            text.addPara("Fleet + officers includes the captains, your skills and files for a Diable boss fleet.");
            if (export.flagship==null)
                text.addPara("You command no active ship. Choose a vacant flagship for the copy or keep the original roster.",GOLD);
            else text.addPara("Flagship     "+export.flagship.name());
            options.addOption("Variants only","export/variants");
            options.addOption("Fleet + officers","export/crew");
        }
        exportBack("Back","categories");
    }

    private void exportBack(String label,String id) {
        options.addOption(label,id);
        options.setShortcut(id,Keyboard.KEY_ESCAPE,false,false,false,true);
    }

    private void exportSeats() {
        screen("Flagship for the boss copy");
        var seats=export.vacant;
        text.addPara(exportTitle,GOLD);
        if (seats.isEmpty()) text.addPara("Every ship has a captain. Free a seat to prepare a boss fleet, or export the original roster.");
        else {
            text.addPara("Choose a vacant ship. Your fleet in the campaign stays as it is.");
            text.addPara("Page "+(seatPage+1)+" of "+((seats.size()+PAGE-1)/PAGE));
            for (int i=seatPage*PAGE;i<Math.min(seats.size(),(seatPage+1)*PAGE);i++) {
                var ship=seats.get(i);
                options.addOption(ship.index()+". "+ship.name()+"  /  "+ship.member().getVariant().getHullSpec().getHullName(),"export/seat/"+i);
            }
            if (seatPage>0) options.addOption("Previous page","export/prev");
            if ((seatPage+1)*PAGE<seats.size()) options.addOption("Next page","export/next");
        }
        options.addOption("Original roster only","export/source", "Include officers without preparing a boss fleet.");
        exportBack("Back","export/back");
    }

    private void exportAction(String cmd) {
        try {
            switch(cmd) {
                case "open" -> {
                    var sector=Global.getSector();
                    export=new FleetExport(sector.getPlayerFleet(),sector.getPlayerPerson());
                    if (exportTitle.isBlank()) exportTitle=export.flagship==null?"":export.flagship.name();
                    exportMenu();
                    return;
                }
                case "back" -> { exportMenu(); return; }
                case "next" -> { seatPage++; exportSeats(); return; }
                case "prev" -> { seatPage--; exportSeats(); return; }
                case "variants","crew" -> {
                    exportTitle=field.getText().strip();
                    if (exportTitle.isEmpty() || exportTitle.length()>60) {
                        text.addPara("Enter a fleet name of 1 to 60 characters.",GOLD);
                        return;
                    }
                    if ("crew".equals(cmd) && export.flagship==null) {
                        seatPage=0;
                        exportSeats();
                        return;
                    }
                }
            }
            var lead=cmd.startsWith("seat/") ? export.vacant.get(Integer.parseInt(cmd.substring(5))) : export.flagship;
            var result=export.build(exportTitle,!"variants".equals(cmd),lead);
            String path=result.save();
            screen("Fleet exported");
            text.addPara(exportTitle,GOLD);
            text.addPara(export.ships.size()+" ships     /     "+result.files()+" files in one export");
            if (result.officers()>0) {
                text.addPara(result.officers()+" officers including the admiral.");
                if (result.boss()) text.addPara("Boss flagship     "+lead.name()+"     /     "+result.fits()+" distinct fits including modules");
                else text.addPara("Original roster only. No boss flagship assigned.");
            }
            text.addPara("Send this file to the fleet author.",GOLD);
            text.addPara(path);
            text.addPara("To get a ZIP, open Unpack Fleet.html in the mod folder and drop the file onto it.");
            options.addOption("Export again","export/back");
            options.addOption("Main menu","categories");
            exit("Close");
        } catch (Exception | LinkageError error) {
            Global.getLogger(Trials.class).error("Fleet export failed",error);
            screen("Export failed");
            text.addPara(Objects.toString(error.getMessage(),"See starsector.log"),GOLD);
            exportBack("Main menu","categories");
        }
    }

    private void browse() {
        var ids=Opponents.find(category,query);
        page=Math.min(page,Math.max(0,(ids.size()-1)/PAGE));
        screen(category.label);
        text.addPara("Your side     /     "+playerLabel());
        text.addPara("Search this category by name or ID");
        field=text.beginTooltip().addTextField(280,5);
        field.setText(query);
        text.addTooltip();
        text.addPara(ids.size()+" matches     /     Page "+(page+1)+" of "+Math.max(1,(ids.size()+PAGE-1)/PAGE));
        if (ids.isEmpty() && query.isBlank() && category==Opponents.Category.TANIA)
            text.addPara("No compatible Tania fleets found. Check starsector.log.",GOLD);
        else if (ids.isEmpty()) text.addPara(category!=Opponents.Category.BOUNTIES?"Try a different search.":"Clear the search or check that MagicBounties is enabled.");
        options.addOption("Search","search");
        for (int i=page*PAGE;i<Math.min(ids.size(),(page+1)*PAGE);i++) {
            var key=ids.get(i);
            String suffix=key.startsWith("diable_damned_") ? " ("+key.substring(key.lastIndexOf('_')+1)+")":"";
            options.addOption(Opponents.label(key)+suffix,"job/"+key,key);
        }
        if (page>0) options.addOption("Previous page","prev");
        if ((page+1)*PAGE<ids.size()) options.addOption("Next page","next");
        options.addOption("Back to categories","categories");
        options.setShortcut("categories",Keyboard.KEY_ESCAPE,false,false,false,true);
    }
    private String playerLabel() {
        if (player!=null) return player.label()+" (trials only)";
        var label=PlayerFleetSwap.current();
        long n=Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy().stream()
                .filter(m->!m.isFighterWing() && !PlayerFleetSwap.shuttle(m)).count();
        return (label==null?"Campaign fleet":label)+" ("+n+" ships)";
    }

    private void fleetAction(String action) {
        try {
            switch(action) {
                case "preview" -> {
                    preview=FleetChoice.prepare(id);
                    screen("Copy fleet");
                    text.addPara(preview.label(),GOLD);
                    text.addPara(preview.summary());
                    text.addPara(preview.command());
                    if (!preview.setup().isEmpty()) text.addPara(preview.setup());
                    text.addPara("Trials only keeps this exact fleet on your side until you close the menu. Choose an opponent next.");
                    text.addPara("Campaign replacement lets you refit or export the ships. It replaces your officers and player skills.");
                    if (preview.fleets().size()>1) text.addPara("Campaign uses one admiral for all groups. Trials keep separate commanders.",GOLD);
                    options.addOption("Use for trials only","fleet/trial",GOLD,null);
                    options.addOption("Replace my campaign fleet...","fleet/confirm");
                    exportBack("Back to setup","back");
                }
                case "trial" -> {
                    player=preview;
                    categories();
                    text.addPara(player.summary());
                }
                case "clear" -> { player=null; categories(); }
                case "confirm" -> {
                    screen("Replace campaign fleet");
                    text.addPara(preview.label(),GOLD);
                    text.addPara(preview.summary());
                    text.addPara(preview.command());
                    text.addPara("Use a test save. This changes your actual ships, officers, level, XP and skills. Crew is added if needed.");
                    if (PlayerFleetSwap.current()!=null)
                        text.addPara("This discards the current test fleet and any refits. The first backup stays available.",GOLD);
                    text.addPara("Use Restore original fleet and skills in Shift + F9 to undo. Campaign events and inventory changes persist.");
                    options.addOption("Replace my fleet and skills","fleet/apply");
                    exportBack("Cancel","back");
                }
                case "apply" -> {
                    PlayerFleetSwap.replace(preview.id(),preview.label(),preview.fleets());
                    player=null;
                    exportTitle="";
                    categories();
                    text.addPara("Campaign fleet replaced. Close to refit, or choose an opponent.");
                }
                case "restore" -> {
                    screen("Restore original fleet");
                    text.addPara("Discard the current ships, refits and officer changes. Restore the original ships, officers and player build?");
                    options.addOption("Restore original fleet and skills","fleet/undo");
                    exportBack("Cancel","categories");
                }
                case "undo" -> {
                    PlayerFleetSwap.restore();
                    player=null;
                    exportTitle="";
                    categories();
                    text.addPara("Original fleet and skills restored.");
                }
            }
        } catch (Exception | LinkageError e) {
            Global.getLogger(Trials.class).error("Fleet selection failed",e);
            screen("Could not switch fleets");
            text.addPara(Objects.toString(e.getMessage(),"See starsector.log"),GOLD);
            exportBack("Main menu","categories");
        }
    }

    private void configure() {
        preview=null;
        screen(Opponents.label(id));
        var preset=Opponents.presets.get(id);
        var s=preset==null?MagicBountyLoader.BOUNTIES.get(id):null;
        text.addPara(id);
        text.addPara("Your side     /     "+playerLabel(),GOLD);
        text.addPara("Both admirals use AI. Battle size follows your settings ("+Global.getSettings().getBattleSize()+").");
        boolean stored=s!=null && s.existing_target_memkey!=null && !Bounties.authored(id);
        if (preset!=null) {
            text.addPara(preset.description());
            if (preset.strength()!=null) text.addPara("Dwellers deploy together without objectives.");
        } else if (stored) {
            reroll=false;
            text.addPara("This job needs an existing fleet in your save. Its current ships and readiness will be copied.",GOLD);
        } else if (Bounties.authored(id) || Bounties.crewRule(id,s))
            text.addPara("Uses current Diable Avionics fleet and officer definitions.");
        else if (Adversary.supports(id,s.job_pick_script)) {
            text.addPara("Uses Adversary's custom officers and combat setup. Campaign events are skipped.");
            if (Global.getSettings().getModManager().isModEnabled("second_in_command"))
                text.addPara("Second-in-Command presets are omitted.",GOLD);
        }
        else if (Bounties.ordo(id,s)) text.addPara("Uses A Fleet Testing Mod's Ordo setup.");
        else if (s.job_pick_script!=null && !s.job_pick_script.isBlank())
            text.addPara("This job has a custom acceptance script. Trials skips quest scripts, so the encounter may differ.",GOLD);
        text.addPara("Each battle starts with fresh copies. DCR exports automatically. Shift + F9 ends the batch.");
        options.addOption("Start "+count+" battle"+(count==1?"":"s"),"start",GOLD,null);
        options.addOption("Battles     "+count,"count");
        options.addOption("Speed     "+speed+"x","speed");
        options.addOption("Player Deploy All     "+(deploy?"On":"Off"),"deploy");
        if (Opponents.allowsObjectives(id)) options.addOption("Objectives     "+(objectives?"Random layout":"Off"),"objectives");
        if (!stored) options.addOption("Enemy fleet     "+(reroll?"Regenerate each battle":"Fixed for batch"),"reroll");
        options.addOption("Copy this fleet...","fleet/preview",GOLD,"Use this fleet on your side for trials or refit it in campaign.");
        options.addOption("Change opponent","browse");
        exit("Close");
    }
    private void speeds(boolean higher) {
        screen("Simulation speed");
        text.addPara("Current setting: "+speed+" combat steps per rendered frame.");
        text.addPara("More steps can lower the frame rate. Compare Effective speed in the run log to see which setting finishes battles fastest.");
        for (int n:TrialSettings.SPEEDS) {
            if ((n>10)==higher) options.addOption(n+"x"+(speed==n?" (current)":""),"speed/"+n);
        }
        if (higher) options.addOption("Lower speeds (1x to 10x)","lower");
        else options.addOption("Higher speeds (12x to 30x)","higher");
        options.addOption("Back to setup","back");
        options.setShortcut("back",Keyboard.KEY_ESCAPE,false,false,false,true);
    }
    public void optionSelected(String label,Object data) {
        try {
            if (data instanceof Opponents.Category c) {
                category=c;
                id=null;
                query="";
                page=0;
                browse();
                return;
            }
            String cmd=String.valueOf(data);
            if (cmd.startsWith("fleet/")) { fleetAction(cmd.substring(6)); return; }
            if (cmd.startsWith("export/")) { exportAction(cmd.substring(7)); return; }
            if (cmd.startsWith("job/")) { id=cmd.substring(4); configure(); return; }
            if (cmd.startsWith("speed/")) { speed=Integer.parseInt(cmd.substring(6)); configure(); return; }
            switch(cmd) {
                case "categories" -> categories();
                case "exit" -> { TrialSettings.restore(); Trials.batch=null; dialog.dismiss(); }
                case "search" -> { query=field.getText().strip(); page=0; browse(); }
                case "prev" -> { page--; browse(); }
                case "next" -> { page++; browse(); }
                case "browse" -> browse();
                case "back" -> configure();
                case "speed" -> speeds(speed>10);
                case "higher" -> speeds(true);
                case "lower" -> speeds(false);
                case "deploy" -> { deploy=!deploy; configure(); }
                case "objectives" -> { objectives=!objectives; configure(); }
                case "reroll" -> { reroll=!reroll; configure(); }
                case "count" -> {
                    screen("Number of battles");
                    text.addPara("Enter a number from 1 to 500 or choose a preset.");
                    field=text.beginTooltip().addTextField(120,5);
                    field.setText(""+count);
                    text.addTooltip();
                    options.addOption("Use entered number","custom");
                    for(int n:new int[]{1,2,5,10,20,30,50,100}) options.addOption(""+n,n);
                    options.addOption("Back","back");
                }
                case "start" -> {
                    batch=new Batch(id,count,speed,deploy,reroll,objectives && Opponents.allowsObjectives(id),player);
                    TrialSettings.begin(speed);
                    TrialSettings.watch(dialog);
                    next();
                }
                case "stop" -> finish("Stopped between battles");
                default -> {
                    String number="custom".equals(cmd)?field.getText().strip():cmd;
                    if (!number.matches("[1-9][0-9]{0,2}") || Integer.parseInt(number)>500) {
                        text.addPara("Choose 1 to 500.",GOLD);
                        return;
                    }
                    count=Integer.parseInt(number);
                    configure();
                }
            }
        } catch (Exception | LinkageError e) { failed(e); }
    }

    private void next() throws Exception {
        countdown=-1;
        screen("Battle "+(batch.completed+1)+" of "+count);
        text.addPara(Opponents.label(id));
        text.addPara("Shift + F9 during combat stops the batch.");
        Trials.batch=batch;
        batch.launch(dialog);
    }

    public void backFromEngagement(EngagementResultAPI result) {
        Trials.batch=null;
        try {
            if (batch==null) throw new IllegalStateException("Missing batch");
            batch.returned(result);
            if (batch.stopped!=null || batch.completed>=count) {
                finish(batch.stopped==null?"Complete":batch.stopped);
                return;
            }
            screen("Battle "+batch.completed+" of "+count+" exported");
            text.addPara(batch.report.score());
            text.addPara("Next battle in 3 seconds.");
            options.addOption("Stop here","stop");
            options.setShortcut("stop",Keyboard.KEY_ESCAPE,false,false,false,true);
            countdown=System.nanoTime()+3_000_000_000L;
        } catch (Exception | LinkageError ex) { failed(ex); }
    }
    public void advance(float amount) {
        if (countdown==-1) return;
        if (System.nanoTime()-countdown>=0) try { next(); } catch (Exception | LinkageError e) { failed(e); }
    }
    private void failed(Throwable error) {
        Global.getLogger(Trials.class).error("The Trials stopped",error);
        finish("Stopped");
        text.addPara(error.getClass().getSimpleName()+" - "+Objects.toString(error.getMessage(),"See starsector.log"),GOLD);
    }
    private void finish(String reason) {
        countdown=-1;
        Trials.batch=null;
        TrialSettings.restore();
        screen(reason);
        if (batch!=null) {
            text.addPara(batch.report.score());
            text.addPara("Reports in saves/common/"+batch.report.prefix);
        }
        batch=null;
        if (id!=null && category==Opponents.Category.TANIA && !Tania.encounter(id).available())
            options.addOption("Change opponent","browse");
        else options.addOption("Back to setup","back");
        exit("Close");
    }
    public void optionMousedOver(String s,Object d) {}
    public Object getContext(){ return null; }
    public Map<String,MemoryAPI> getMemoryMap(){ return Collections.emptyMap(); }
}
