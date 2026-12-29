package blackbox;

import com.fs.starfarer.api.*;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.characters.*;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.fleet.*;
import com.fs.starfarer.api.loading.*;
import com.fs.starfarer.api.ui.*;
import com.fs.starfarer.settings.StarfarerSettings;
import data.scripts.combatanalytics.CombatDataExporter;
import data.scripts.combatanalytics.data.CombatResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import org.json.*;
import blackbox.FleetExport.Mode;
import static blackbox.Tests.stub;

public final class ExportTests {
    static FleetMemberAPI member(String name, ShipVariantAPI v, PersonAPI captain, boolean mothballed) {
        return stub(FleetMemberAPI.class,(k,a)->switch(k) {
            case "getShipName" -> name;
            case "getRepairTracker" -> stub(RepairTrackerAPI.class,(s,x)->s.equals("getBaseCR")?.62f:null);
            case "getStatus" -> stub(FleetMemberStatusAPI.class,(s,x)->s.equals("getHullFraction")?.83f:null);
            case "getVariant" -> v;
            case "getCaptain" -> captain;
            case "isMothballed" -> mothballed;
            default -> {assert !k.startsWith("set"):k; yield null;}
        });
    }

    static PersonAPI player() {
        var skill=stub(SkillSpecAPI.class,(k,a)->k.equals("getId")?"gunnery_implants":null);
        var level=stub(MutableCharacterStatsAPI.SkillLevelAPI.class,(k,a)->switch(k){
            case "getLevel" -> 2f;
            case "getSkill" -> skill;
            default -> null;
        });
        var stats=stub(MutableCharacterStatsAPI.class,(k,a)->switch(k){
            case "getLevel" -> 15;
            case "getSkillsCopy" -> List.of(level);
            default -> null;
        });
        return stub(PersonAPI.class,(k,a)->switch(k){
            case "getStats" -> stats;
            case "getMemoryWithoutUpdate" -> Tests.memory;
            case "getName" -> new FullName("Conrad","Ford",FullName.Gender.MALE);
            case "getId" -> "admiral";
            default -> null;
        });
    }

    static ShipVariantAPI variant(ShipVariantAPI child) {
        var hull=stub(ShipHullSpecAPI.class,(k,a)->k.equals("getHullId")?child==null?"part":"parent":null);
        var group=new WeaponGroupSpec(WeaponGroupType.ALTERNATING);
        group.setAutofireOnByDefault(true);
        group.addSlot("WS001");
        return stub(ShipVariantAPI.class,(k,a)->switch(k){
            case "getHullSpec" -> hull;
            case "isGoalVariant" -> true;
            case "getModuleSlots" -> child==null?List.of():List.of("arm");
            case "getStationModules" -> child==null?Map.of():Map.of("arm","part");
            case "getModuleVariant" -> child;
            case "getFittedWeaponSlots" -> List.of("WS001");
            case "getWeaponId" -> "diableavionics_banishsmall";
            case "getWeaponGroups" -> List.of(group);
            case "getWings" -> Arrays.asList(null,"wing");
            case "getSMods","getSModdedBuiltIns" -> new LinkedHashSet<>(Set.of("enhanced"));
            case "getSuppressedMods" -> Set.of("suppressed");
            case "getTags" -> List.of("paintjob");
            case "getNumFluxCapacitors" -> 10;
            default -> {assert !k.startsWith("set"):k;yield null;}
        });
    }

    static JSONObject export(FleetExport.Bundle bundle,Map<String,String> saved) throws Exception {
        String path=bundle.export();
        assert path.startsWith("saves/common/Black Box/Exports/") && path.endsWith("_"+bundle.key()+"/");
        String prefix=path.substring("saves/common/".length());
        var files=new JSONObject();
        for (String file:bundle.files().keySet()) {
            String text=saved.get(prefix+file);
            assert text!=null && text.endsWith("\n"):file;
            files.put(file,file.endsWith(".csv")?text:new JSONObject(text));
        }
        return files;
    }

    public static void main(String[] args) throws Exception {
        var saved=new HashMap<String,String>();
        Global.setSettings(stub(SettingsAPI.class,(k,a)->switch(k) {
            case "getModManager" -> stub(ModManagerAPI.class,(s,x)->null);
            case "writeTextFileToCommon" -> saved.put((String)a[0],(String)a[1]);
            case "fileExistsInCommon" -> saved.containsKey(a[0]);
            case "readTextFileFromCommon" -> saved.get(a[0]);
            default -> null;
        }));
        var fleet=Tests.fleet(false);
        var player=player();
        var v=variant(variant(null));
        var empty=stub(PersonAPI.class,(k,a)->k.equals("isDefault")?true:null);
        var data=fleet.getFleetData();
        data.addFleetMember(member("Cold Approach",v,Tests.person(),false));
        data.addFleetMember(member("Out",v,null,true));
        data.addFleetMember(member("Cold Approach",v,empty,false));
        data.addFleetMember(member("Night's Answer",v,null,false));
        var extractor=new FleetExport(fleet,player);
        assert extractor.ships.size()==3 && extractor.mothballed==1;
        assert extractor.flagship==null && extractor.vacant.size()==2;
        var classic=export(extractor.build("Signal Lost",Mode.VARIANTS,null),saved);
        assert classic.length()==6;
        var fit=classic.getJSONObject("exported_01_parent.variant");
        assert fit.getBoolean("goalVariant") && fit.getInt("fluxCapacitors")==10;
        assert fit.getJSONArray("sModdedBuiltIns").length()==1 && fit.getJSONArray("tags").length()==1;
        assert fit.getJSONArray("wings").getString(0).equals("");
        var group=fit.getJSONArray("weaponGroups").getJSONObject(0);
        assert group.getString("mode").equals("ALTERNATING") && group.getBoolean("autofire");
        assert group.getJSONObject("weapons").getString("WS001").equals("diableavionics_banishsmall");
        var raw=export(extractor.build("Signal Lost",Mode.CREW,null),saved);
        assert raw.length()==7 && raw.getJSONObject("Source/officers.json").isNull("flagship");
        try { extractor.build("Signal Lost",Mode.DIABLE,extractor.ships.get(0)); throw new AssertionError(); }
        catch(IllegalArgumentException expected) {}
        var pack=extractor.build("Signal Lost",Mode.DIABLE,extractor.vacant.get(1));
        assert pack.boss() && pack.officers()==2 && pack.fits()==2;
        var files=export(pack,saved);
        assert !files.has("Handcrafted/For the coder.txt");
        var officers=files.getJSONObject("Source/officers.json");
        assert officers.isNull("flagship") && officers.getBoolean("command_shuttle");
        assert officers.getJSONObject("officers").getJSONObject("admiral").getJSONObject("skills").getInt("gunnery_implants")==2;
        var roster=files.getJSONObject("Handcrafted/data/config/fleets/da_signal_lost.json");
        assert roster.getJSONObject("flagship").getString("ship_name").equals("Night's Answer");
        assert !roster.has("assignments");
        var escorts=roster.getJSONArray("ships");
        assert escorts.length()==2;
        assert escorts.getJSONObject(0).getString("variant").equals("da_signal_lost_parent");
        assert escorts.getJSONObject(1).getString("variant").equals("da_signal_lost_parent");
        assert escorts.getJSONObject(0).getString("officer").equals("captain_01");
        assert escorts.getJSONObject(1).has("officer") && escorts.getJSONObject(1).isNull("officer");
        assert escorts.getJSONObject(1).getString("ship_name").equals("Cold Approach (2)");
        assert files.getJSONObject("Handcrafted/bounty-roster.json").getJSONObject("da_signal_lost")
                .getJSONObject("fleet_preset_ships").getInt("da_signal_lost_parent")==2;
        assert !files.getJSONObject("Handcrafted/data/variants/da_signal_lost/da_signal_lost_parent.variant").getBoolean("goalVariant");
        assert files.getString("Handcrafted/rule-row.csv").contains("DAConfigureBounty da_signal_lost");
        assert data.getMembersListCopy().get(3).getCaptain()==null;
        saved.clear();
        checkMenu(fleet,player,saved);
        data.addFleetMember(member("Flagship",v,player,false));
        var assigned=new FleetExport(fleet,player);
        assert assigned.flagship.index()==5;
        var source=export(assigned.build("Signal Lost",Mode.DIABLE,assigned.flagship),saved).getJSONObject("Source/officers.json");
        assert !source.getBoolean("command_shuttle") && source.getJSONObject("flagship").getInt("index")==5;
        var plain=assigned.build("Signal Lost",Mode.CREW,assigned.flagship);
        var crew=export(plain,saved);
        assert !crew.has("Handcrafted/bounty-roster.json") && crew.length()==9;
        assert crew.getJSONObject("Source/officers.json").getJSONObject("officers").getJSONObject("admiral")
                .getJSONObject("skills").getInt("gunnery_implants")==2;
        var reserve=Tests.person();
        var pool=stub(FleetDataAPI.class,(k,a)->switch(k) {
            case "getMembersListCopy" -> data.getMembersListCopy();
            case "getOfficersCopy" -> List.of(stub(OfficerDataAPI.class,(s,x)->s.equals("getPerson")?reserve:null));
            default -> null;
        });
        var extra=stub(CampaignFleetAPI.class,(k,a)->switch(k) {
            case "getFleetData" -> pool;
            case "getFaction" -> fleet.getFaction();
            default -> null;
        });
        var all=new FleetExport(extra,player).build("With reserve",Mode.CREW,null);
        assert all.officers()==3;
        assert export(all,saved).getJSONObject("Source/officers.json")
                .getJSONObject("officers").has("reserve_1");
        SavedFleetTests.run();
        System.out.println("Four fleet options passed, with modules, officers and a command shuttle.");
    }

    public static void checkFilesOnDisk(CombatResult combat) throws Exception {
        var saves=Path.of(System.getProperty("com.fs.starfarer.settings.paths.saves"));
        var root=saves.resolve("common");
        var factory=Arrays.stream(StarfarerSettings.class.getMethods())
                .filter(m->m.getReturnType()==SettingsAPI.class && m.getParameterCount()==0).findFirst().orElseThrow();
        var settings=(SettingsAPI)factory.invoke(null);
        Global.setSettings(settings);
        var fleet=Tests.fleet(false);
        fleet.getFleetData().addFleetMember(member("Echo",variant(variant(null)),null,false));
        var export=new FleetExport(fleet,player());
        for (var mode:List.of(Mode.VARIANTS,Mode.CREW,Mode.DIABLE)) {
            var bundle=export.build("Test",mode,export.vacant.get(0));
            var folder=saves.getParent().resolve(bundle.export());
            for (String name:bundle.files().keySet()) {
                var file=folder.resolve(name);
                String text=Files.readString(file);
                if (name.endsWith(".csv")) assert text.equals(bundle.files().get(name));
                else assert new JSONObject(text).length()>0;
                assert !Files.exists(folder.resolve(name+".data"));
            }
        }
        String report="Black Box/1234/summary.tsv";
        ExportFiles.write(report,"first");
        ExportFiles.write(report,"second");
        assert Files.readString(root.resolve(report)).equals("second");
        assert !settings.fileExistsInCommon(report);
        for (String name:List.of("Black Box/Fleets/test","Other/report.tsv",report)) {
            settings.writeTextFileToCommon(name,"normal");
            assert Files.readString(root.resolve(name+".data")).equals("normal");
        }
        String dcr=CombatDataExporter.export(List.of(combat)).location;
        assert dcr.endsWith(".tsv") && Files.size(saves.getParent().resolve(dcr))>0:dcr;
        System.out.println("Direct fleet files, batch updates, DCR reports and ordinary .data writes passed.");
    }

    static void checkMenu(CampaignFleetAPI fleet,PersonAPI player,Map<String,String> saved) throws Exception {
        Global.setSector(stub(SectorAPI.class,(k,a)->switch(k) {
            case "getPlayerFleet" -> fleet;
            case "getPlayerPerson" -> player;
            default -> null;
        }));
        var choices=new ArrayList<Object>();
        var options=stub(OptionPanelAPI.class,(k,a)->{
            if (k.equals("addOption")) choices.add(a[1]);
            if (k.equals("clearOptions")) choices.clear();
            return null;
        });
        var field=stub(TextFieldAPI.class,(k,a)->k.equals("getText")?"Signal Lost":null);
        var tooltip=stub(TooltipMakerAPI.class,(k,a)->k.equals("addTextField")?field:null);
        var italics=new ArrayList<String>();
        var text=Tests.pickerText(tooltip,italics);
        var dialog=new BlackBoxDialog();
        dialog.init(stub(InteractionDialogAPI.class,(k,a)->switch(k) {
            case "getTextPanel" -> text;
            case "getOptionPanel" -> options;
            case "getVisualPanel" -> stub(VisualPanelAPI.class,(s,x)->null);
            default -> null;
        }));
        for(String choice:List.of("open","crew","back","diable","seat/1","back","variants")) {
            assert choices.contains("export/"+choice):choices;
            dialog.optionSelected("","export/"+choice);
        }
        assert saved.keySet().stream().allMatch(s->s.startsWith("Black Box/Exports/") &&
                (s.endsWith(".variant") || s.endsWith(".json") || s.endsWith(".csv"))):saved.keySet();
        assert saved.keySet().stream().map(s->s.split("/")[2]).distinct().count()==3;
        assert saved.keySet().stream().filter(s->s.endsWith("/Source/officers.json")).count()==2;
        assert saved.keySet().stream().anyMatch(s->s.endsWith("/Handcrafted/rule-row.csv"));
        assert choices.contains("categories") && BlackBox.batch==null;
        dialog.optionSelected("","categories");
        assert italics.size()==1 : "Repeated the greeting on return to the menu";
        dialog.optionSelected("","export/open");
        assert choices.equals(List.of("export/variants","export/save","export/crew","export/diable","categories")):choices;
        dialog.optionSelected("","export/save");
        assert saved.containsKey("Black Box/Fleets/bb_signal_lost") : choices;
        assert choices.contains(Opponents.Category.SAVED);
        dialog.optionSelected("",Opponents.Category.SAVED);
        assert choices.contains("job/saved/bb_signal_lost");
        dialog.optionSelected("","job/saved/bb_signal_lost");
        assert choices.contains("start") && !choices.contains("reroll");
    }
}
