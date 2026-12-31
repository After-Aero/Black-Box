package blackbox;

import com.fs.starfarer.api.Global;
import blackbox.FleetExport.Mode;
import blackbox.FleetGenerator.*;
import blackbox.observer.FleetObserver;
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
import static blackbox.Opponents.Category.*;

final class BlackBoxDialog implements InteractionDialogPlugin {
    private static final Color GOLD=new Color(255,195,103);
    private static final int PAGE=5;
    private static final MenuGreetings GREETINGS=new MenuGreetings(new Random());
    private static final String SPECIAL_TITLE="Remnant, Threat and Dwellers";
    private static final String MODDED_TITLE="Modded encounters";
    private static final String EXPORT_TITLE="Save, import or export fleet";
    private static final String SAVE_FLEET="Save fleet in Black Box";
    private static final List<Opponents.Category> SPECIAL=List.of(REMNANT,THREAT,DWELLER);
    private InteractionDialogAPI dialog;
    private OptionPanelAPI options;
    private TextPanelAPI text;
    private String query="";
    private TextFieldAPI field,dpField;
    private int page, count=10, speed=2;
    private boolean deploy=true,reroll,changingFaction;
    private ObjectiveLayout objectives=ObjectiveLayout.RANDOM;
    private Batch batch;
    private FleetExport export;
    private SavedFleets.Selection selection;
    private FleetChoice player,preview;
    private FleetGenerator generator,lastRoll;
    private String targetDP="240";
    private String exportTitle="";
    private int seatPage;
    private long countdown=-1;
    private Opponents.Category category;

    public void init(InteractionDialogAPI d) {
        dialog=d;
        text=d.getTextPanel();
        options=d.getOptionPanel();
        dialog.getVisualPanel().showImagePortion("aero_black_box","logo",480,300,0,0,480,300);
        categories(GREETINGS.onOpen());
    }
    private void categories() {
        categories(GREETINGS.onReturn());
    }
    private void categories(String greeting) {
        export=null;
        selection=null;
        preview=null;
        if (lastRoll!=null) {
            generator=lastRoll;
            targetDP=String.valueOf(lastRoll.target);
            lastRoll=null;
        }
        screen("Pick a fleet");
        if (player==null) {
            detail("Your side",playerLabel());
            text.addPara("Pick a fleet to fight against, command yourself or take into the campaign for refitting.");
        } else {
            detail("Your side",fleetLabel(player.id(),player.name())+" (simulations only)");
            text.addPara(FleetChoice.summary(player.fleets(),true));
            text.addPara("Pick an opponent. Their encounter sets the battle conditions. You keep your lineup until you switch back or close Black Box.");
            text.addPara("Save and export both use your campaign fleet.");
        }
        boolean swapped=PlayerFleetSwap.current()!=null;
        if (swapped)
            text.addPara("You've replaced your campaign fleet. Restore it before disabling Black Box.",GOLD);
        if (FleetObserver.enabled(Global.getSector()))
            text.addPara("Campaign Admiral AI is on. Press "+BlackBox.ADMIRAL_SHORTCUT+" on the campaign map to take command back.",GOLD);
        text.addPara("Each completed fight automatically saves an enhanced DCR report to disk and updates the batch summary.",GOLD);
        text.addPara("Intel (E) > Black Box keeps your last 5 batches across campaigns and your last 20 fights until you load a save.");
        text.highlightFirstInLastPara("Intel (E) > Black Box",GOLD);
        // Starsector scrolls to the last paragraph as the menu fills up.
        if (greeting!=null) text.addPara(greeting,Color.LIGHT_GRAY).italicize();
        options.addOption("Generate faction fleet...","generate","Pick a faction and a DP target. Fight the fleet, take its side or refit it.");
        options.addOption(VANILLA.label+"...",VANILLA,"Armadas, patrols, defense fleets and Askonia quest fleets.");
        options.addOption(SPECIAL_TITLE+"...","special");
        options.addOption(BOUNTIES.label,BOUNTIES);
        var extra=extraCategories();
        if (!extra.isEmpty()) options.addOption(MODDED_TITLE+"...","more",String.join(", ",extra.stream().map(c->c.label).toList()));
        options.addOption(SAVED.label,SAVED);
        if (player!=null) options.addOption("Use my campaign fleet","fleet/clear");
        if (swapped) options.addOption("Restore original fleet and skills","fleet/restore",GOLD,null);
        options.addOption(EXPORT_TITLE,"export/open",GOLD,"Save your campaign fleet, import a shared fleet or export files for a mod.");
        escapeOption("Close/Contain","exit");
    }

    private List<Opponents.Category> extraCategories() {
        var extra=new ArrayList<Opponents.Category>();
        if (Ibb.load()) extra.add(IBB);
        if (Tania.enabled()) extra.add(TANIA);
        if (Kol.enabled()) extra.add(KOL);
        return extra;
    }

    private void group(boolean special) {
        var choices=special?SPECIAL:extraCategories();
        if (choices.isEmpty()) { categories(); return; }
        screen(special?SPECIAL_TITLE:MODDED_TITLE);
        detail("Your side",playerLabel());
        if (special) text.addPara("Pick a preset here. For a Remnant fleet with a specific DP target, use Generate faction fleet... on the main menu.");
        for (var c:choices) options.addOption(c.label,c);
        escapeOption("Back to categories","categories");
    }
    private void screen(String title) {
        field=dpField=null;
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
    private void fileOption(String title,String id,String description) {
        detail(title,description);
        if ("export/save".equals(id)) options.addOption(title,id,GOLD,null);
        else options.addOption(title,id);
    }

    private void exportMenu() {
        screen(EXPORT_TITLE);
        if (player!=null) text.addPara("Save and export use your campaign fleet. Your other fleet stays selected for simulations.",GOLD);
        text.addPara(units(export.ships.size(),"active ship")+"     /     "+units(export.mothballed,"mothballed ship")+" excluded");
        if (export.ships.isEmpty()) {
            text.addPara("You need an active ship to save or export. You can still import a fleet.",GOLD);
        } else {
            text.addPara("Fleet name for saves and exports (1 to 60 characters)");
            field=text.beginTooltip().addTextField(320,5);
            field.setText(exportTitle);
            text.addTooltip();
            if (export.flagship!=null) detail("Flagship",export.flagship.name());
            fileOption(SAVE_FLEET,"export/save","Use this fleet on either side in any campaign. Reusing a name keeps both versions.");
            fileOption("Export variants only","export/variants","One .variant file per ship and module.");
        }
        fileOption("Import Black Box Fleet by filename...","import","Add a shared .data file to Saved fleets.");
        if (!export.ships.isEmpty()) {
            fileOption("Export fleet + officers","export/crew","Variants and officers.json with captain assignments and skills for you and every officer.");
            if (BlackBox.lunaOption("bb_showDiableExport"))
                fileOption("Diable export","export/diable","Writes a fleet definition for Diable Avionics.");
            text.addPara("Mod files normally go in "+ExportFiles.location(ExportFiles.MODDING));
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
                var saved=SavedFleets.save(exportTitle,result,export.ships.size());
                screen("Fleet saved");
                text.addPara("< you are now available for selection/elimination. >",Color.LIGHT_GRAY).italicize();
                text.addPara(saved.title(),GOLD);
                text.addPara("You'll find it under Saved fleets in every campaign. Each fight starts with the damage and base CR you just saved.");
                text.addPara("To share this fleet, send this file.");
                text.addPara(ExportFiles.location(ExportFiles.SAVED)+saved.name()+".data",GOLD);
                escapeOption("Back to exports","export/back");
                options.addOption("Main menu","categories");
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
            exportLocation(path);
            text.addPara("To share a playable copy, choose Export again, then "+SAVE_FLEET+".");
            text.highlightFirstInLastPara(SAVE_FLEET,GOLD);
            escapeOption("Export again","export/back");
            options.addOption("Main menu","categories");
            options.addOption("Close/Contain","exit");
        } catch (Exception | LinkageError error) {
            Global.getLogger(BlackBox.class).error("Fleet export failed",error);
            screen("save".equals(cmd)?"Could not save fleet":"Export failed");
            problem(error);
            escapeOption("Main menu","categories");
        }
    }

    private void exportLocation(String path) {
        text.addPara(path,GOLD);
        if (path.startsWith("saves/common/"))
            text.addPara("Black Box used the saves folder because it couldn't write to the mods folder.");
    }

    private void searchField() {
        field=text.beginTooltip().addTextField(280,5);
        field.setText(query);
        text.addTooltip();
    }

    private void factionMenu() {
        screen("Choose a faction");
        detail("Your side",playerLabel());
        text.addPara("Pick a faction, then set the DP target. You can fight the result or keep it on your side and generate another fleet.");
        text.addPara("Search by faction name or ID");
        searchField();
        var choices=FleetGenerator.find(query);
        int pages=Math.max(1,(choices.size()+PAGE-1)/PAGE);
        page=Math.min(page,pages-1);
        if (choices.isEmpty()) text.addPara(query.isEmpty()?"No factions available for fleet generation."
                :"No matches. Clear the field and press Search to see the whole list.",GOLD);
        if (pages>1) text.addPara("Page "+(page+1)+" of "+pages);
        options.addOption("Search","generate/search");
        for (int i=page*PAGE;i<Math.min(choices.size(),(page+1)*PAGE);i++) {
            var f=choices.get(i);
            options.addOption(f.getDisplayName(),f,f.getId());
        }
        if (page>0) options.addOption("Previous page","generate/prev");
        if (page+1<pages) options.addOption("Next page","generate/next");
        if (changingFaction) escapeOption("Back to settings","generate/edit");
        else escapeOption("Back to categories","categories");
    }

    private void generatorMenu() {
        screen("Generate a faction fleet");
        detail("Your side",playerLabel());
        text.addPara("Starsector builds up to three fleets. You'll see the one closest to your target before you decide.");
        text.addPara("Target DP (1 to 999)");
        dpField=text.beginTooltip().addTextField(120,5);
        dpField.setText(targetDP);
        text.addTooltip();
        options.addOption("Faction     "+generator.faction.getDisplayName()+"...","generate/faction");
        if (generator.remnant()) {
            text.addPara("Remnants use their own loadouts. Pick a core grade or let Starsector mix them.");
            options.addOption("AI cores     "+generator.cores.label+"...","generate/cores");
        } else {
            text.addPara("Leave the defaults for a typical patrol. Officer levels and personalities follow faction doctrine.");
            options.addOption("Ship quality     "+generator.quality.label+"...","generate/quality");
            options.addOption("Officers     "+generator.officers.label+"...","generate/officers");
        }
        options.addOption("Admiral skills     "+(generator.admiral?"Faction default":"Off"),"generate/admiral",
                "Off skips fleet-wide skills. The commander keeps personal combat skills.");
        options.addOption("Generate fleet","generate/roll",GOLD,null);
        if (lastRoll!=null) escapeOption("Cancel changes","fleet/view");
        else escapeOption("Back to factions","generate/list");
    }

    private void generatorAction(String action) {
        if (dpField!=null) targetDP=dpField.getText().strip();
        switch (action) {
            case "search" -> { query=field.getText().strip(); page=0; factionMenu(); }
            case "prev" -> { page--; factionMenu(); }
            case "next" -> { page++; factionMenu(); }
            case "list" -> { changingFaction=false; factionMenu(); }
            case "faction" -> { changingFaction=true; query=""; page=0; factionMenu(); }
            case "edit" -> {
                if (generator==lastRoll) generator=new FleetGenerator(lastRoll.faction,lastRoll);
                generatorMenu();
            }
            case "admiral" -> { generator.admiral=!generator.admiral; generatorMenu(); }
            case "quality" -> {
                screen("Ship quality");
                detail("Current",generator.quality.label);
                text.addPara("Faction default lets Starsector outfit the fleet. Pristine skips random D-mods.");
                text.addPara("The S-mod options start with pristine ships. The number is a target average for combat ships. Individual fits can vary.");
                for (var q:Quality.values()) options.addOption(q.label,q);
                escapeOption("Back","generate/edit");
            }
            case "officers" -> {
                screen("Officers");
                detail("Current",generator.officers.label);
                detail("Commander only","No additional officers.");
                detail("Vanilla maximum","Up to "+generator.officerLimit()+" officers plus the commander for this faction. The fleet needs enough eligible ships.");
                text.addPara("This changes how many officers you get. Officer Training can still raise their level cap.");
                for (var o:Officers.values()) options.addOption(o.label,o);
                escapeOption("Back","generate/edit");
            }
            case "cores" -> {
                screen("AI cores");
                detail("Current",generator.cores.label);
                text.addPara("Faction default mixes core grades according to fleet size and hull class. Pick a grade to use it for every assigned core, including the commander.");
                text.addPara("Starsector still decides which ships get a core.");
                for (var c:Cores.values()) options.addOption(c.label,c);
                escapeOption("Back","generate/edit");
            }
            case "roll","again" -> {
                if (!targetDP.matches("[1-9][0-9]{0,2}")) {
                    text.addPara("Enter a whole number from 1 to 999 DP.",GOLD);
                    return;
                }
                try {
                    generator.target=Integer.parseInt(targetDP);
                    preview=generator.generate();
                    lastRoll=generator;
                } catch (RuntimeException | LinkageError error) {
                    var faction=generator.faction;
                    Global.getLogger(BlackBox.class).error("Could not generate "+faction.getId(),error);
                    text.addPara("Could not generate a fleet for "+faction.getDisplayName()+". Try another faction or DP target.",GOLD);
                    return;
                }
                fleetMenu();
            }
        }
    }

    private void selectFleet(String key) {
        selection=null;
        try {
            if (category==SAVED) {
                selection=new SavedFleets.Selection(key);
                String label=Opponents.label(key);
                String info=Opponents.presets.get(key).description();
                if (!label.equals(selection.title)) info="File title     "+selection.title+"\n"+info;
                preview=new FleetChoice(key,label,List.of(selection.load()),info);
            } else preview=FleetChoice.prepare(key);
            fleetMenu();
        } catch (Exception | LinkageError error) {
            Global.getLogger(BlackBox.class).error("Could not preview "+key,error);
            preview=null;
            screen("Could not load fleet");
            if (selection!=null) detail("Saved fleet",selection.title+" / "+selection.location());
            problem(error);
            if (error instanceof IllegalArgumentException) deleteOption(key);
            escapeOption("Back to fleet list","browse");
        }
    }

    private void fleetMenu() {
        if (lastRoll!=null) {
            generator=lastRoll;
            targetDP=String.valueOf(lastRoll.target);
            screen(generator.faction.getDisplayName()+"     /     Target "+targetDP+" DP");
        } else screen(fleetLabel(preview.id(),preview.label()));
        detail("Your side",playerLabel());
        text.addPara(preview.summary(),GOLD);
        text.addPara(preview.roster());
        text.addPara(preview.command());
        if (preview.commander()!=null)
            detail(preview.fleets().size()>1?"Lead admiral skills":"Admiral skills",preview.admiralSkills());
        if (category==BOUNTIES) detail("Bounty ID",preview.id());
        if (!preview.canBorrow()) text.addPara(preview.setup(),GOLD);
        else if (!preview.setup().isEmpty()) text.addPara(preview.setup());
        if (preview.fleets().size()>1)
            text.addPara("Each group keeps its admiral in simulations. In the campaign, the first admiral commands all groups.",GOLD);
        options.addOption("Use as opponent...","fleet/battle",GOLD,"Fight this fleet yourself or run an AI batch against it.");
        if (preview.canBorrow()) {
            options.addOption("Use as my side","fleet/simulate",GOLD,
                    "Pick an opponent next. Your campaign fleet stays untouched. Closing Black Box clears your selection.");
            options.addOption("Replace my campaign fleet...","fleet/confirm",
                    "Take these ships into the campaign to refit or export them. You'll confirm the swap first.");
        }
        if (lastRoll!=null) {
            options.addOption("Roll again","generate/again","Generate another fleet with the same settings.");
            options.addOption("Change settings...","generate/edit");
            escapeOption("Back to categories","categories");
        } else {
            if (preview.canRegenerate()) options.addOption("Roll again","fleet/again","Rebuild this fleet. A handcrafted fleet may come out exactly the same.");
            deleteOption(preview.id());
            escapeOption("Back to fleet list","browse");
        }
    }

    private void deleteOption(String key) {
        if (selection!=null) options.addOption("Delete saved fleet...","delete/"+key);
    }

    private void confirmDeletion(String key) {
        if (selection==null || !key.equals(selection.id)) return;
        try {
            selection.check();
        } catch (java.io.IOException e) {
            screen("Could not delete saved fleet");
            text.addPara(e.getMessage(),GOLD);
            escapeOption("Back to fleet list","browse");
            return;
        }
        screen("Delete saved fleet?");
        String label=Opponents.label(key);
        text.addPara(fleetLabel(key,label),GOLD);
        if (!label.equals(selection.title)) detail("File title",selection.title);
        text.addPara(selection.location());
        text.addPara("This permanently deletes the file for all campaigns.",GOLD);
        text.addPara("Your campaign fleet, other versions and battle reports stay intact.");
        if (player!=null && player.id().equals(key))
            text.addPara("You can still use this lineup until you change sides or close Black Box.");
        escapeOption("Cancel",preview==null?"browse":"fleet/view");
        options.addOption("Delete saved fleet",selection);
    }

    private void deleteFleet(SavedFleets.Selection deletion) throws Exception {
        try {
            deletion.confirm();
        } catch (Exception e) {
            Global.getLogger(BlackBox.class).error("Could not delete "+deletion.name,e);
            screen("Could not delete saved fleet");
            problem(e);
            escapeOption("Back to fleet list","browse");
            return;
        }
        SavedFleets.refresh();
        browse();
        text.addPara("Deleted "+deletion.name+".data.",GOLD);
    }

    private void browse() {
        preview=null;
        selection=null;
        var ids=Opponents.find(category,query);
        page=Math.min(page,Math.max(0,(ids.size()-1)/PAGE));
        screen(category.label);
        detail("Your side",playerLabel());
        text.addPara(switch (category) {
            case SAVED -> "Pick a fleet for either side. Each ship starts with the damage and base CR you saved.";
            case BOUNTIES -> "You can test a bounty without taking the job. Some targets need to exist in your save.";
            case THREAT -> "Start with a lone Fabricator or give it some company. Overwhelming is a custom stress test.";
            case DWELLER -> "Feeble starts with a handful of Tendrils. Extreme brings two Maws.";
            case REMNANT -> "Each Ordo keeps its own admiral and fleet skills, even if you bring ten.";
            case VANILLA -> "Search for Askonia to find Hyder's defense fleet and three quest fleets with level 15 commanders. No quest progress needed.";
            case TANIA -> "Tania supplies the ships and officers. You can use them on either side without starting the quests.";
            case KOL -> "Pick a boss, an abyssal patrol or a Knights expedition. Elysian capacitors can recharge faster if your campaign fleet is near a star.";
            case IBB -> "Even bounties you've already collected are fair game. This list depends on your enabled mods.";
        });
        text.addPara(switch (category) {
            case SAVED -> "Search by fleet name or filename";
            case BOUNTIES -> "Search by mod, bounty, faction or ID";
            case IBB -> "Search by captain or flagship";
            case VANILLA -> "Search by fleet, faction or ID";
            default -> "Search by name, description or ID";
        });
        searchField();
        if (!ids.isEmpty()) {
            text.addPara(units(ids.size(),"fleet")+(ids.size()>PAGE?"     /     Page "+(page+1)+" of "+((ids.size()+PAGE-1)/PAGE):""));
        } else if (!query.isBlank()) {
            text.addPara("No matches. Clear the field and press Search to see the whole list.",GOLD);
        } else if (category==Opponents.Category.SAVED) {
            text.addPara("No saved fleets yet. Choose "+EXPORT_TITLE+" on the main menu to save or import one.",GOLD);
        } else if (category==Opponents.Category.BOUNTIES) {
            text.addPara("No bounties loaded. Check that MagicBounties is enabled.",GOLD);
        } else {
            text.addPara("No compatible fleets found. Check starsector.log for details.",GOLD);
        }
        options.addOption("Search","search");
        for (int i=page*PAGE;i<Math.min(ids.size(),(page+1)*PAGE);i++) {
            var key=ids.get(i);
            String label=fleetLabel(key,Opponents.label(key));
            if (key.startsWith("diable_damned_")) label+=" ("+key.substring(key.lastIndexOf('_')+1)+")";
            options.addOption(label,"job/"+key,key);
        }
        if (page>0) options.addOption("Previous page","prev");
        if ((page+1)*PAGE<ids.size()) options.addOption("Next page","next");
        switch (category) {
            case THREAT, REMNANT, DWELLER -> escapeOption("Back to "+SPECIAL_TITLE,"special");
            case IBB, TANIA, KOL -> escapeOption("Back to "+MODDED_TITLE,"more");
            default -> escapeOption("Back to categories","categories");
        }
    }

    private static String fleetLabel(String id,String label) {
        return SavedFleets.imported(id)?label+" [Imported]":label;
    }

    private String playerLabel() {
        if (player!=null) return fleetLabel(player.id(),player.label())+" (simulations only)";
        long n=Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy().stream()
                .filter(m->!m.isFighterWing() && !PlayerFleetSwap.shuttle(m)).count();
        return fleetLabel(PlayerFleetSwap.currentId(),FleetChoice.campaignName())+" ("+units(n,"ship")+")";
    }

    private void fleetAction(String action) {
        try {
            if (preview!=null && !preview.canBorrow() &&
                    (action.equals("simulate") || action.equals("confirm") || action.equals("apply"))) return;
            switch(action) {
                case "view" -> fleetMenu();
                case "battle" -> configure();
                case "again" -> selectFleet(preview.id());
                case "simulate" -> {
                    player=preview;
                    categories();
                }
                case "clear" -> { player=null; categories(); }
                case "confirm" -> {
                    screen("Replace campaign fleet");
                    text.addPara(fleetLabel(preview.id(),preview.name()),GOLD);
                    text.addPara(preview.summary());
                    text.addPara(preview.command());
                    text.addPara("Use a test save. This replaces your ships, officers, level, XP and skills.",GOLD);
                    if (preview.commander()==null) text.addPara("This fleet has no admiral. You'll start at level 1 with no skills.",GOLD);
                    if (preview.fleets().size()>1) text.addPara("The first admiral will command all groups.",GOLD);
                    if (PlayerFleetSwap.current()!=null)
                        text.addPara("You'll lose the current test fleet and its refits. Restore still brings back your original fleet.",GOLD);
                    else text.addPara("Black Box keeps your original fleet and skills. It adds crew if the new ships need it.");
                    text.addPara("Use "+BlackBox.SHORTCUT+" to restore your fleet and skills. Purchases, cargo changes and quest progress carry over.");
                    options.addOption("Replace my fleet and skills","fleet/apply");
                    escapeOption("Cancel","fleet/view");
                }
                case "apply" -> {
                    PlayerFleetSwap.replace(preview.id(),preview.label(),preview.fleets());
                    player=null;
                    exportTitle="";
                    categories(null);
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
                    categories(null);
                    text.addPara("Original fleet and skills restored.",GOLD);
                    text.addPara("< you have been returned to your fleet/labour/dreams. lucky you. >",Color.LIGHT_GRAY).italicize();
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
        String id=preview.id();
        screen("Battle setup");
        var yourShips=player==null?List.of(Global.getSector().getPlayerFleet()):player.fleets();
        String yourName=player==null?fleetLabel(PlayerFleetSwap.currentId(),FleetChoice.campaignName())
                :fleetLabel(player.id(),player.name());
        detail("Your side",yourName+"     /     "+FleetChoice.summary(yourShips,true));
        detail("Opponent",fleetLabel(id,preview.name())+"     /     "+preview.summary());
        text.addPara("Battle size "+Global.getSettings().getBattleSize()+"     /     AI batch     "+units(count,"fight")+" at "+speed+"x");
        text.addPara("Both sides fight fully crewed. Ships keep their base CR, including bonuses.");
        var preset=Opponents.presets.get(id);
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
        if (preview.canRegenerate()) detail("Enemy fleet",reroll
                ?"Fight the previewed fleet first. Generate a new lineup for each subsequent fight."
                :"Keep the same ships and captains for this batch.");
        else if (lastRoll!=null) detail("Enemy fleet","This lineup stays fixed for the batch. Comparing refits? Pick the same opponent from Saved fleets.");
        text.addPara(BlackBox.SHORTCUT+" stops the fight. Earlier results are saved.");
        text.highlightFirstInLastPara(BlackBox.SHORTCUT,GOLD);
        options.addOption("Start "+count+" AI battle"+(count==1?"":"s"),"start",GOLD,null);
        options.addOption("Fight it myself","manual",GOLD,"One fight at your usual speed. You deploy, give orders and fly your flagship. The same reports are saved.");
        options.addOptionTooltipAppender("manual",(tip,other)->
                tip.addPara("< you wish to introduce human error. personally. may we observe/enjoy? >",Color.LIGHT_GRAY,6f).italicize());
        options.addOption("AI battles     "+count,"count");
        options.addOption("Speed     "+speed+"x","speed");
        options.addOption("Player Deploy All     "+(deploy?"On":"Off"),"deploy");
        if (allowObjectives) options.addOption("Objectives     "+objectives.label,"objectives");
        if (preview.canRegenerate()) options.addOption("Enemy fleet     "+(reroll?"Regenerate each battle":"Fixed for batch"),"reroll");
        escapeOption("Back to fleet","fleet/view");
        options.addOption("Close/Contain","exit");
    }
    private void objectiveMenu() {
        screen("Objectives");
        detail("Current",objectives.label);
        text.addPara("Random layout follows the encounter's usual rules. Off removes all capture points.");
        text.addPara("Comparing refits? Use the same saved opponent and fixed layout for both batches. The four points stay put. Terrain can change.");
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
            if (data instanceof SavedFleets.Selection deletion) { deleteFleet(deletion); return; }
            if (data instanceof FactionAPI choice) {
                generator=new FleetGenerator(choice,generator);
                generatorMenu();
                return;
            }
            if (data instanceof Quality q) { generator.quality=q; generatorMenu(); return; }
            if (data instanceof Officers o) { generator.officers=o; generatorMenu(); return; }
            if (data instanceof Cores c) { generator.cores=c; generatorMenu(); return; }
            if (data instanceof ObjectiveLayout layout) {
                objectives=layout;
                configure();
                return;
            }
            if (data instanceof Opponents.Category c) {
                category=c;
                query="";
                page=0;
                if (category==Opponents.Category.SAVED) SavedFleets.refresh();
                browse();
                return;
            }
            String cmd=String.valueOf(data);
            if (cmd.startsWith("generate/")) { generatorAction(cmd.substring(9)); return; }
            if (cmd.startsWith("fleet/")) { fleetAction(cmd.substring(6)); return; }
            if (cmd.startsWith("export/")) { exportAction(cmd.substring(7)); return; }
            if (cmd.startsWith("delete/") && category==SAVED) { confirmDeletion(cmd.substring(7)); return; }
            if (cmd.startsWith("job/")) { selectFleet(cmd.substring(4)); return; }
            if (cmd.startsWith("speed/")) { speed=Integer.parseInt(cmd.substring(6)); configure(); return; }
            switch(cmd) {
                case "categories" -> categories();
                case "generate" -> { category=null; changingFaction=false; query=""; page=0; factionMenu(); }
                case "special" -> group(true);
                case "more" -> group(false);
                case "exit" -> { BlackBoxSettings.restore(); BlackBox.batch=null; dialog.dismiss(); }
                case "import" -> {
                    if (field!=null) exportTitle=field.getText();
                    screen("Import a saved fleet");
                    try {
                        ExportFiles.prepareImports();
                    } catch (java.io.IOException | RuntimeException error) {
                        Global.getLogger(BlackBox.class).warn("Could not create the import folder",error);
                        text.addPara("Black Box couldn't create the folder. Check that you can write to it.",GOLD);
                    }
                    text.addPara("Put the .data file here. If asked, keep both files. Enter the filename you see in the folder.");
                    text.addPara(ExportFiles.location(ExportFiles.IMPORTED),GOLD);
                    text.addPara("Leave the file there. You'll find the fleet under Saved fleets, marked [Imported].");
                    field=text.beginTooltip().addTextField(340,5);
                    text.addTooltip();
                    options.addOption("Add to saved fleets","import/add");
                    escapeOption("Back","export/back");
                }
                case "import/add" -> {
                    try {
                        query=SavedFleets.addFile(field.getText());
                        category=SAVED;
                        SavedFleets.refresh();
                        page=0;
                        browse();
                        text.addPara("Imported "+query+".data.",GOLD);
                    } catch (Exception e) {
                        text.addPara("Could not import that file. "+e.getMessage(),GOLD);
                    }
                }
                case "search" -> { query=field.getText().strip(); page=0; browse(); }
                case "prev" -> { page--; browse(); }
                case "next" -> { page++; browse(); }
                case "browse" -> {
                    if (category==SAVED) SavedFleets.refresh();
                    browse();
                }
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
                    escapeOption("Back to setup","back");
                }
                case "start","manual" -> {
                    batch=new Batch(preview,count,speed,deploy,reroll,objectives,player,"manual".equals(cmd));
                    if (!batch.manual) {
                        BlackBoxSettings.begin(batch.speed);
                        BlackBoxSettings.watch(dialog);
                    }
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
        screen(batch.manual?"Manual battle":"Battle "+(batch.completed+1)+" of "+batch.count);
        detail("Opponent",batch.label);
        text.addPara(BlackBox.SHORTCUT+(batch.manual?" ends this fight without saving a result."
                :" stops the batch and discards this fight. Earlier results are safe."));
        BlackBox.batch=batch;
        batch.launch(dialog);
    }

    public void backFromEngagement(EngagementResultAPI result) {
        BlackBox.batch=null;
        try {
            if (batch==null) throw new IllegalStateException("Missing batch");
            batch.returned(result);
            if (batch.stopped!=null || batch.completed>=batch.count) {
                finish(batch.stopped==null?"Complete":batch.stopped);
                return;
            }
            screen("Battle "+batch.completed+" of "+batch.count+" saved");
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
            String files=batch.report.finish(batch.completed);
            var report=batch.report.result();
            if (report.exportIssue==null && batch.stopped!=null) {
                if (report.interrupted) text.addPara("The unfinished fight doesn't count.");
                else text.addPara("The last fight counts. All files saved on retry.");
            }
            if (batch.completed>0) {
                detail("Your side",batch.report.score());
                text.addPara(SessionIntel.finish(batch),GOLD);
                text.addPara(units(batch.completed,"fight")+(report.exportIssue==null?" saved in":" counted."));
                exportLocation(batch.report.output.location());
            }
            if (report.exportIssue==null) text.addPara(files);
            else text.addPara(files,GOLD);
        }
        batch=null;
        if (preview==null) escapeOption("Main menu","categories");
        else {
            if (!Opponents.available(preview.id())) escapeOption("Back to fleet list","browse");
            else escapeOption("Back to setup","back");
            options.addOption("Main menu","categories");
        }
        options.addOption("Close/Contain","exit");
    }
    public void optionMousedOver(String s,Object d) {}
    public Object getContext(){ return null; }
    public Map<String,MemoryAPI> getMemoryMap(){ return Collections.emptyMap(); }
}
