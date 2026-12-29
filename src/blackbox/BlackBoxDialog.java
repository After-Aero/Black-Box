package blackbox;

import com.fs.starfarer.api.Global;
import blackbox.FleetExport.Mode;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.combat.EngagementResultAPI;
import com.fs.starfarer.api.impl.campaign.ids.BattleObjectives;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.TextFieldAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import java.awt.Color;
import java.util.*;
import org.lwjgl.input.Keyboard;
import org.magiclib.bounty.MagicBountyLoader;
import static blackbox.Opponents.Category.*;

final class BlackBoxDialog implements InteractionDialogPlugin {
    private static final Color GOLD=new Color(255,195,103);
    private static final int PAGE=5;
    private static final List<Opponents.Category> MAIN=List.of(THREAT,DWELLER,REMNANT,DEFENSE,PATROLS,BOUNTIES,SAVED);
    private InteractionDialogAPI dialog;
    private OptionPanelAPI options;
    private TextPanelAPI text;
    private String query="",id;
    private TextFieldAPI field;
    private int page, count=10, speed=2;
    private boolean deploy=true, reroll;
    private ObjectiveLayout objectives=ObjectiveLayout.RANDOM;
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
        dialog.getVisualPanel().showImagePortion("aero_black_box","logo",480,300,0,0,480,300);
        categories(true);
    }
    private void categories() {
        categories(false);
    }
    private void categories(boolean opening) {
        export=null;
        preview=null;
        screen("Pick a fight");
        if (opening) text.addPara("< You have been cleared to conduct/undergo/partake. >",Color.LIGHT_GRAY).italicize();
        detail("Your side",playerLabel());
        if (player==null) {
            text.addPara("Pick an opponent. The AI flies fresh copies of both fleets. Losses stay in the simulation.");
            text.addPara("Want to use their ships? Select the fleet and choose Copy this fleet...");
            text.highlightFirstInLastPara("Copy this fleet...",GOLD);
        } else {
            text.addPara(player.summary());
            text.addPara("Pick an opponent. You keep this lineup until you switch back or close the menu.");
            text.addPara("Save and export both use your campaign fleet.");
        }
        boolean swapped=PlayerFleetSwap.current()!=null;
        if (swapped)
            text.addPara("You've replaced your campaign fleet. Restore it before disabling Black Box.",GOLD);
        text.addPara("Every completed fight automatically exports an enhanced DCR report and updates the batch summary.",GOLD);
        text.addPara("You can review your last 20 fights under Intel (E) > Black Box. Run 500 fights and you'll still have all 500 reports on disk.");
        text.highlightFirstInLastPara("Intel (E) > Black Box",GOLD);
        for (var c:MAIN) options.addOption(c.label,c);
        var extra=extraCategories();
        if (extra.size()==1) options.addOption(extra.get(0).label,extra.get(0));
        if (extra.size()>1) options.addOption("More opponents...","more",String.join(", ",extra.stream().map(c->c.label).toList()));
        if (player!=null) options.addOption("Use campaign fleet again","fleet/clear");
        if (swapped) options.addOption("Restore original fleet and skills","fleet/restore");
        options.addOption("Save or export fleet","export/open",GOLD,"Save your campaign fleet for simulations or export files for a mod.");
        closeOption();
    }

    private List<Opponents.Category> extraCategories() {
        var extra=new ArrayList<Opponents.Category>();
        if (Ibb.load()) extra.add(IBB);
        if (Tania.enabled()) extra.add(TANIA);
        if (Kol.enabled()) extra.add(KOL);
        return extra;
    }

    private void moreCategories() {
        var extra=extraCategories();
        if (extra.size()<2) { categories(); return; }
        screen("Pick a fight     /     Page 2");
        detail("Your side",playerLabel());
        for (var c:extra) options.addOption(c.label,c);
        escapeOption("Previous page","categories");
    }
    private void screen(String title) {
        field=null;
        options.clearOptions();
        text.clear();
        text.addPara("BLACK BOX     /     "+title,GOLD);
    }
    private void detail(String label,String value) {
        text.addPara(label+"     "+value);
        text.highlightFirstInLastPara(label,GOLD);
    }
    private static String units(long n,String noun) {
        return n+" "+noun+(n==1?"":"s");
    }
    private void closeOption() {
        escapeOption("Close/Contain","exit");
    }
    private void escapeOption(String title,String id) {
        options.addOption(title,id);
        // After the ninth button there's no number key. A second shortcut would print "null" before the label.
        if (options instanceof UIPanelAPI panel) {
            var rows=panel.getChildrenCopy2();
            if (rows.size()>9 && rows.get(rows.size()-1) instanceof ButtonAPI button) {
                button.setShortcut(Keyboard.KEY_ESCAPE,true);
                return;
            }
        }
        options.setShortcut(id,Keyboard.KEY_ESCAPE,false,false,false,true);
    }
    private void exportMenu() {
        screen("Save or export your campaign fleet");
        if (player!=null) text.addPara("These options use your campaign fleet. Your other fleet stays selected for simulations.",GOLD);
        text.addPara(units(export.ships.size(),"active ship")+"     /     "+units(export.mothballed,"mothballed ship")+" excluded");
        if (export.ships.isEmpty()) {
            text.addPara("You need an active ship. Command shuttles and standalone wings don't count.",GOLD);
        } else {
            text.addPara("Fleet name (1 to 60 characters)");
            field=text.beginTooltip().addTextField(320,5);
            field.setText(exportTitle);
            text.addTooltip();
            if (export.flagship!=null) detail("Flagship",export.flagship.name());
            detail("Variants only","One .variant file per ship and module.");
            detail("Save fleet","Fight or copy this fleet under Saved fleets in any campaign. Reusing a name keeps both versions.");
            detail("Fleet + officers","Variants and officers.json with captain assignments and skills for you and every officer.");
            detail("Diable export","Writes a fleet definition for Diable Avionics.");
            options.addOption("Variants only","export/variants");
            options.addOption("Save fleet","export/save",GOLD,null);
            options.addOption("Fleet + officers","export/crew");
            options.addOption("Diable export","export/diable");
        }
        escapeOption("Back","categories");
    }

    private void exportSeats() {
        screen("Choose a flagship for Diable export");
        var seats=export.vacant;
        text.addPara(exportTitle,GOLD);
        if (seats.isEmpty()) text.addPara("Every active ship has a captain. Unassign one on the fleet screen and try again.");
        else {
            text.addPara("Pick the admiral's flagship for the export. Your campaign fleet stays as it is.");
            if (seats.size()>PAGE) text.addPara("Page "+(seatPage+1)+" of "+((seats.size()+PAGE-1)/PAGE));
            for (int i=seatPage*PAGE;i<Math.min(seats.size(),(seatPage+1)*PAGE);i++) {
                var ship=seats.get(i);
                options.addOption(ship.index()+". "+ship.name()+"  /  "+ship.member().getVariant().getHullSpec().getHullName(),"export/seat/"+i);
            }
            if (seatPage>0) options.addOption("Previous page","export/prev");
            if ((seatPage+1)*PAGE<seats.size()) options.addOption("Next page","export/next");
        }
        escapeOption("Back","export/back");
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
                case "variants","save","diable","crew" -> {
                    exportTitle=field.getText().strip();
                    if (exportTitle.isEmpty() || exportTitle.length()>60) {
                        text.addPara("Give the fleet a name between 1 and 60 characters.",GOLD);
                        return;
                    }
                    if ("diable".equals(cmd) && export.flagship==null) {
                        seatPage=0;
                        exportSeats();
                        return;
                    }
                }
            }
            var lead=cmd.startsWith("seat/") ? export.vacant.get(Integer.parseInt(cmd.substring(5))) : export.flagship;
            Mode mode=cmd.startsWith("seat/")?Mode.DIABLE:Mode.valueOf(cmd.toUpperCase(Locale.ROOT));
            var result=export.build(exportTitle,mode,lead);
            if (mode==Mode.SAVE) {
                String filename=SavedFleets.save(exportTitle,result,export.ships.size());
                screen("Fleet saved");
                text.addPara(exportTitle,GOLD);
                text.addPara("You'll find it under Saved fleets in every campaign. Each fight starts with the hull damage and combat readiness you just saved.");
                text.addPara("To share this fleet, send this file.");
                text.addPara("saves/common/"+SavedFleets.DIRECTORY+filename+".data",GOLD);
                options.addOption("Saved fleets",Opponents.Category.SAVED,GOLD,null);
                options.addOption("Main menu","categories");
                closeOption();
                return;
            }
            String path=result.export();
            screen("Fleet exported");
            text.addPara(exportTitle,GOLD);
            text.addPara(units(export.ships.size(),"ship")+"     /     "+units(result.files().size(),"file"));
            if (result.officers()>0) {
                text.addPara(units(result.officers(),"officer")+" including the admiral.");
                if (result.boss()) detail("Flagship",lead.name()+"     /     "+units(result.fits(),"distinct fit")+" including modules");
            }
            text.addPara(path,GOLD);
            text.addPara("To share a playable copy, choose Export again, then Save fleet.");
            text.highlightFirstInLastPara("Save fleet",GOLD);
            options.addOption("Export again","export/back");
            options.addOption("Main menu","categories");
            closeOption();
        } catch (Exception | LinkageError error) {
            Global.getLogger(BlackBox.class).error("Fleet export failed",error);
            screen("save".equals(cmd)?"Could not save fleet":"Export failed");
            problem(error);
            escapeOption("Main menu","categories");
        }
    }

    private void browse() {
        var ids=Opponents.find(category,query);
        page=Math.min(page,Math.max(0,(ids.size()-1)/PAGE));
        screen(category.label);
        detail("Your side",playerLabel());
        text.addPara(switch (category) {
            case SAVED -> "Pick a fleet to fight it. To put it on your side, choose Copy this fleet...";
            case BOUNTIES -> "You can test a bounty without taking the job. Some targets need to exist in your save.";
            case THREAT -> "Start with a lone Fabricator or give it some company. Overwhelming is a custom stress test.";
            case DWELLER -> "Feeble starts with a handful of Tendrils. Extreme brings two Maws.";
            case REMNANT -> "Each Ordo keeps its own admiral and fleet skills, even if you bring ten.";
            case DEFENSE -> "Looking for the Diktat? Try Hyder or Caden for the two defense armadas.";
            case PATROLS -> "Try Askonia for the quest fleets with level 15 commanders. No quest progress needed.";
            case TANIA -> "Tania supplies the ships and officers. You can fight or copy them without starting the quests.";
            case KOL -> "Fight or copy a boss, an abyssal patrol or a Knights expedition. Elysian capacitors can recharge faster if your campaign fleet is near a star.";
            case IBB -> "Even bounties you've already collected are fair game. This list depends on your enabled mods.";
        });
        text.addPara(switch (category) {
            case SAVED -> "Search by fleet name or filename";
            case BOUNTIES -> "Search by mod, bounty, faction or ID";
            case IBB -> "Search by captain or flagship";
            case DEFENSE, PATROLS -> "Search by fleet, faction or ID";
            default -> "Search by name, description or ID";
        });
        field=text.beginTooltip().addTextField(280,5);
        field.setText(query);
        text.addTooltip();
        if (!ids.isEmpty()) {
            text.addPara(units(ids.size(),"fleet")+(ids.size()>PAGE?"     /     Page "+(page+1)+" of "+((ids.size()+PAGE-1)/PAGE):""));
        } else if (!query.isBlank()) {
            text.addPara("No matches. Clear the field and press Search to see the whole list.",GOLD);
        } else if (category==Opponents.Category.SAVED) {
            text.addPara("No saved fleets yet. Choose Save or export fleet on the main menu, then Save fleet.",GOLD);
        } else if (category==Opponents.Category.BOUNTIES) {
            text.addPara("No bounties loaded. Check that MagicBounties is enabled.",GOLD);
        } else {
            text.addPara("No compatible fleets found. Check starsector.log for details.",GOLD);
        }
        options.addOption("Search","search");
        if (category==Opponents.Category.SAVED) options.addOption("Import by filename...","import");
        for (int i=page*PAGE;i<Math.min(ids.size(),(page+1)*PAGE);i++) {
            var key=ids.get(i);
            String suffix=key.startsWith("diable_damned_") ? " ("+key.substring(key.lastIndexOf('_')+1)+")":"";
            options.addOption(Opponents.label(key)+suffix,"job/"+key,key);
        }
        if (page>0) options.addOption("Previous page","prev");
        if ((page+1)*PAGE<ids.size()) options.addOption("Next page","next");
        escapeOption("Back to categories",MAIN.contains(category) || extraCategories().size()<2?"categories":"more");
    }
    private String playerLabel() {
        if (player!=null) return player.label()+" (simulations only)";
        var label=PlayerFleetSwap.current();
        long n=Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy().stream()
                .filter(m->!m.isFighterWing() && !PlayerFleetSwap.shuttle(m)).count();
        return (label==null?"Campaign fleet":label)+" ("+units(n,"ship")+")";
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
                    detail("Use for simulations only","Pick an opponent next. Their encounter sets the battle conditions. Closing the menu clears your selection.");
                    detail("Replace my campaign fleet","Swap your ships, officers and skills so you can refit or export this fleet.");
                    if (preview.fleets().size()>1) text.addPara("Each group keeps its admiral in simulations. In the campaign, the first admiral commands all groups.",GOLD);
                    options.addOption("Use for simulations only","fleet/simulate",GOLD,null);
                    options.addOption("Replace my campaign fleet...","fleet/confirm");
                    escapeOption("Back to setup","back");
                }
                case "simulate" -> {
                    player=preview;
                    categories();
                }
                case "clear" -> { player=null; categories(); }
                case "confirm" -> {
                    screen("Replace campaign fleet");
                    text.addPara(preview.label(),GOLD);
                    text.addPara(preview.summary());
                    text.addPara(preview.command());
                    text.addPara("Use a test save. This replaces your ships, officers, level, XP and skills.",GOLD);
                    if (PlayerFleetSwap.current()!=null)
                        text.addPara("You'll lose the current test fleet and its refits. Restore still brings back your original fleet.",GOLD);
                    else text.addPara("Black Box keeps your original fleet and skills. It adds crew if the new ships need it.");
                    text.addPara("Use Shift + F9 to restore your fleet and skills. Purchases, cargo changes and quest progress carry over.");
                    options.addOption("Replace my fleet and skills","fleet/apply");
                    escapeOption("Cancel","back");
                }
                case "apply" -> {
                    PlayerFleetSwap.replace(preview.id(),preview.label(),preview.fleets());
                    player=null;
                    exportTitle="";
                    categories();
                    text.addPara("Fleet replaced. Close the menu to refit, or pick an opponent now.",GOLD);
                }
                case "restore" -> {
                    screen("Restore original fleet");
                    text.addPara("You'll get back the ships, officers, level, XP and skills you had before the first swap.");
                    text.addPara("You'll lose the test fleet, including new ships and refits. Save or export anything you want to keep first.",GOLD);
                    text.addPara("This won't undo purchases, story points spent or quest progress.");
                    options.addOption("Restore original fleet and skills","fleet/undo");
                    escapeOption("Cancel","categories");
                }
                case "undo" -> {
                    PlayerFleetSwap.restore();
                    player=null;
                    exportTitle="";
                    categories();
                    text.addPara("Your original fleet, officers and skills are back.",GOLD);
                }
            }
        } catch (Exception | LinkageError e) {
            Global.getLogger(BlackBox.class).error("Fleet selection failed",e);
            screen("Could not switch fleets");
            problem(e);
            escapeOption("Main menu","categories");
        }
    }

    private void configure() {
        preview=null;
        screen(Opponents.label(id));
        var preset=Opponents.presets.get(id);
        var s=preset==null?MagicBountyLoader.BOUNTIES.get(id):null;
        detail("Your side",playerLabel());
        text.addPara("AI vs AI     /     Battle size "+Global.getSettings().getBattleSize()+"     /     "+units(count,"fight")+" at "+speed+"x");
        var method=preset==null?Bounties.reader(id,s):null;
        boolean stored=method==Bounties.Reader.EXISTING || (preset!=null && preset.category()==Opponents.Category.SAVED);
        if (stored) reroll=false;
        if (preset!=null) {
            text.addPara(preset.description());
        } else {
            detail("Bounty ID",id);
            if (method==Bounties.Reader.SCRIPT_SKIPPED)
                text.addPara("Skipping "+s.job_pick_script+". This fleet may be missing custom officers or refits.",GOLD);
            else if (stored || method==Bounties.Reader.ADVERSARY_OFFICERS) text.addPara(method.description,GOLD);
            else if (!method.description.isEmpty()) text.addPara(method.description);
            if ((method==Bounties.Reader.ADVERSARY || method==Bounties.Reader.ADVERSARY_OFFICERS)
                    && Global.getSettings().getModManager().isModEnabled("second_in_command"))
                text.addPara("No Second-in-Command preset in this fight.",GOLD);
        }
        detail("Player Deploy All",deploy
                ?"Send in reserves as deployment points free up. The usual DP cap applies."
                :"Let your admiral hold ships in reserve.");
        boolean allowObjectives=Opponents.allowsObjectives(id);
        if (!allowObjectives) {
            detail("Objectives",preset.category()==Opponents.Category.DWELLER
                    ?"No capture points. The Dwellers use Deploy All."
                    :"No capture points in this encounter.");
        } else if (objectives==ObjectiveLayout.OFF) {
            detail("Objectives","No capture points to fight over.");
        } else if (objectives.fixed()) {
            detail("Objectives",objectives.label+". Same four points every fight.");
        } else if (preset!=null && preset.category()==Opponents.Category.THREAT) {
            detail("Objectives","Random layout, even in small Threat battles.");
        } else {
            detail("Objectives","Random layout if the fight is big enough.");
        }
        if (!stored) detail("Enemy fleet",reroll
                ?"Generate a new fleet each fight. Handcrafted fleets can still come out the same."
                :"Keep the same ships and captains for this batch.");
        text.addPara("Shift + F9 stops the batch. Finished fights are saved.");
        text.highlightFirstInLastPara("Shift + F9",GOLD);
        options.addOption("Start "+count+" battle"+(count==1?"":"s"),"start",GOLD,null);
        options.addOption("Battles     "+count,"count");
        options.addOption("Speed     "+speed+"x","speed");
        options.addOption("Player Deploy All     "+(deploy?"On":"Off"),"deploy");
        if (allowObjectives) options.addOption("Objectives     "+objectives.label,"objectives");
        if (!stored) options.addOption("Enemy fleet     "+(reroll?"Regenerate each battle":"Fixed for batch"),"reroll");
        options.addOption("Copy this fleet...","fleet/preview",GOLD,"Use this fleet for simulations only, or replace your campaign fleet to refit it.");
        options.addOption("Change opponent","browse");
        closeOption();
    }
    private void objectiveMenu() {
        screen("Objectives");
        detail("Current",objectives.label);
        text.addPara("Random layout follows the encounter's usual rules. Off removes all capture points.");
        text.addPara("Comparing refits? Pick the same fixed layout for both batches. All four points stay put, even in small fights. Terrain can still change.");
        text.addPara("Hover over a fixed layout to preview it.",GOLD);
        for (var layout:ObjectiveLayout.values()) {
            if (layout==objectives) options.addOption(layout.label,layout,GOLD,null);
            else options.addOption(layout.label,layout);
            if (layout.fixed()) options.addOptionTooltipAppender(layout,(tip,other)->previewLayout(tip,layout));
        }
        escapeOption("Back to setup","back");
    }

    private static void previewLayout(TooltipMakerAPI tip,ObjectiveLayout layout) {
        float width=tip.getWidthSoFar();
        var map=Global.getSettings().createCustom(width,172f,null);
        map.addComponent(tip.createLabel("Enemy",Color.LIGHT_GRAY)).inTMid(0);
        map.addComponent(tip.createLabel("Your fleet",Color.LIGHT_GRAY)).inBMid(0);
        float scale=Math.min(0.017f,(width-76f)/10000f);
        for (var point:layout.points) {
            String name=switch (point.type()) {
                case BattleObjectives.COMM_RELAY -> "Relay";
                case BattleObjectives.NAV_BUOY -> "Nav buoy";
                default -> "Sensor";
            };
            var label=tip.createLabel(name,point.type().equals(BattleObjectives.COMM_RELAY)?GOLD:new Color(139,212,255));
            var size=label.getPosition();
            map.addComponent(label).inTL((width-size.getWidth())/2+point.x()*scale,(172f-size.getHeight())/2-point.y()*scale);
        }
        tip.addCustom(map,0);
        if (layout==ObjectiveLayout.VANILLA_DIAGONAL)
            tip.addPara("Both comm relays are on your half of the map.",4f);
    }

    private void speeds(boolean higher) {
        screen("Simulation speed");
        detail("Current speed",speed+"x     /     "+units(speed,"combat step")+" per frame");
        text.addPara("Starsector's native speed setting keeps the simulation at full fidelity.");
        text.addPara("30x runs 30 combat steps per frame. Your CPU sets the pace, so you may get less than a 30x speedup.");
        text.addPara("Check Effective speed in runs.tsv for the actual speedup.");
        text.highlightFirstInLastPara("Effective speed",GOLD);
        for (int n:BlackBoxSettings.SPEEDS) {
            if ((n>10)==higher) options.addOption(n+"x"+(speed==n?" (current)":""),"speed/"+n);
        }
        if (higher) options.addOption("Lower speeds (1x to 10x)","lower");
        else options.addOption("Higher speeds (12x to 30x)","higher");
        escapeOption("Back to setup","back");
    }
    public void optionSelected(String label,Object data) {
        try {
            if (data instanceof ObjectiveLayout layout) {
                objectives=layout;
                configure();
                return;
            }
            if (data instanceof Opponents.Category c) {
                category=c;
                id=null;
                query="";
                page=0;
                if (category==Opponents.Category.SAVED) SavedFleets.refresh();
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
                case "more" -> moreCategories();
                case "exit" -> { BlackBoxSettings.restore(); BlackBox.batch=null; dialog.dismiss(); }
                case "import" -> {
                    screen("Import a saved fleet");
                    text.addPara("Use a .data file made with Save fleet. Put it in this folder, then enter just the filename.");
                    text.addPara("saves/common/"+SavedFleets.DIRECTORY,GOLD);
                    field=text.beginTooltip().addTextField(340,5);
                    text.addTooltip();
                    options.addOption("Add to saved fleets","import/add");
                    escapeOption("Back","browse");
                }
                case "import/add" -> {
                    try {
                        SavedFleets.addFile(field.getText());
                        SavedFleets.refresh();
                        query=field.getText().strip().replaceFirst("[.]data$","");
                        page=0;
                        browse();
                    } catch (Exception e) {
                        text.addPara("Could not import that file. "+e.getMessage(),GOLD);
                    }
                }
                case "search" -> { query=field.getText().strip(); page=0; browse(); }
                case "prev" -> { page--; browse(); }
                case "next" -> { page++; browse(); }
                case "browse" -> browse();
                case "back" -> configure();
                case "speed" -> speeds(speed>10);
                case "higher" -> speeds(true);
                case "lower" -> speeds(false);
                case "deploy" -> { deploy=!deploy; configure(); }
                case "objectives" -> objectiveMenu();
                case "reroll" -> { reroll=!reroll; configure(); }
                case "count" -> {
                    screen("Number of battles");
                    text.addPara("Each fight starts fresh. Every completed fight gets its own DCR report and updates the batch totals.");
                    text.addPara("Choose a preset below or enter a whole number from 1 to 500.");
                    text.highlightFirstInLastPara("1 to 500",GOLD);
                    field=text.beginTooltip().addTextField(120,5);
                    field.setText(""+count);
                    text.addTooltip();
                    options.addOption("Use entered number","custom");
                    for(int n:new int[]{1,2,5,10,20,30,50,100}) options.addOption(""+n,n);
                    options.addOption("Back","back");
                }
                case "start" -> {
                    batch=new Batch(id,count,speed,deploy,reroll,objectives,player);
                    BlackBoxSettings.begin(speed);
                    BlackBoxSettings.watch(dialog);
                    next();
                }
                case "stop" -> finish("Stopped between battles");
                default -> {
                    String number="custom".equals(cmd)?field.getText().strip():cmd;
                    if (!number.matches("[1-9][0-9]{0,2}") || Integer.parseInt(number)>500) {
                        text.addPara("Enter a whole number from 1 to 500, then choose Use entered number.",GOLD);
                        return;
                    }
                    count=Integer.parseInt(number);
                    configure();
                }
            }
        } catch (Exception | LinkageError e) {
            if (category==Opponents.Category.SAVED && batch==null) {
                Global.getLogger(BlackBox.class).error("Could not load saved fleet",e);
                screen("Could not load saved fleet");
                problem(e);
                escapeOption("Main menu","categories");
            } else failed(e);
        }
    }

    private void next() throws Exception {
        countdown=-1;
        screen("Battle "+(batch.completed+1)+" of "+count);
        detail("Opponent",batch.label);
        text.addPara("Shift + F9 stops the batch and discards this fight. Earlier results are safe.");
        BlackBox.batch=batch;
        batch.launch(dialog);
    }

    public void backFromEngagement(EngagementResultAPI result) {
        BlackBox.batch=null;
        try {
            if (batch==null) throw new IllegalStateException("Missing batch");
            batch.returned(result);
            if (batch.stopped!=null || batch.completed>=count) {
                finish(batch.stopped==null?"Complete":batch.stopped);
                return;
            }
            screen("Battle "+batch.completed+" of "+count+" saved");
            detail(result.didPlayerWin()?"Victory":"Defeat",batch.label);
            detail("Your side",batch.report.score());
            text.addPara("Next fight in 3 seconds. Choose Stop here to finish with this result.");
            escapeOption("Stop here","stop");
            countdown=System.nanoTime()+3_000_000_000L;
        } catch (Exception | LinkageError ex) { failed(ex); }
    }
    public void advance(float amount) {
        if (countdown==-1) return;
        if (System.nanoTime()-countdown>=0) try { next(); } catch (Exception | LinkageError e) { failed(e); }
    }
    private void problem(Throwable error) {
        String message=error.getMessage();
        if (message!=null && !message.isBlank()) text.addPara(message,GOLD);
        if (message==null || !message.contains("starsector.log"))
            text.addPara("See starsector.log for details.");
    }
    private void failed(Throwable error) {
        Global.getLogger(BlackBox.class).error("Black Box stopped",error);
        finish("Stopped");
        problem(error);
    }
    private void finish(String reason) {
        countdown=-1;
        BlackBox.batch=null;
        BlackBoxSettings.restore();
        screen(reason);
        if (batch!=null) {
            detail("Opponent",batch.label);
            if (batch.stopped!=null) text.addPara("The unfinished fight doesn't count.");
            if (batch.completed>0) {
                detail("Your side",batch.report.score());
                text.addPara("Close the menu, press E and open Black Box to review your last 20 fights. Loading a save clears that list.");
                text.highlightFirstInLastPara("Black Box",GOLD);
                text.addPara(units(batch.completed,"result")+" saved in");
                text.addPara("saves/common/"+batch.report.prefix,GOLD);
                text.addPara("Start with summary.tsv for the batch or runs.tsv for individual fights and their DCR files.");
            } else text.addPara("No battles completed in this batch.");
        }
        batch=null;
        if (id!=null && !Opponents.available(id))
            options.addOption("Change opponent","browse");
        else options.addOption("Back to setup","back");
        closeOption();
    }
    public void optionMousedOver(String s,Object d) {}
    public Object getContext(){ return null; }
    public Map<String,MemoryAPI> getMemoryMap(){ return Collections.emptyMap(); }
}
