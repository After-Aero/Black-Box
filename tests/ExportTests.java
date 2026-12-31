package blackbox;

import com.fs.starfarer.api.*;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.characters.*;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.fleet.*;
import com.fs.starfarer.api.impl.SharedSettings;
import com.fs.starfarer.api.loading.*;
import com.fs.starfarer.api.ui.*;
import com.fs.starfarer.settings.StarfarerSettings;
import data.scripts.combatanalytics.BlackBoxResult;
import data.scripts.combatanalytics.CombatDataExporter;
import data.scripts.combatanalytics.ExportCheck;
import data.scripts.combatanalytics.ExportFileWrite;
import data.scripts.combatanalytics.damagedetection.DamageDetectorResult;
import data.scripts.combatanalytics.data.CombatResult;
import data.scripts.combatanalytics.data.Damage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import lunalib.backend.ui.settings.LunaSettingsLoader;
import org.lazywizard.lazylib.JSONUtils;
import org.json.*;
import blackbox.FleetExport.Mode;
import static blackbox.Tests.stub;

public final class ExportTests {
    static FleetMemberAPI member(String name, ShipVariantAPI v, PersonAPI captain, boolean mothballed) {
        return stub(FleetMemberAPI.class,(k,a)->switch(k) {
            case "getShipName" -> name;
            case "getRepairTracker" -> stub(RepairTrackerAPI.class,(s,x)->s.equals("getBaseCR")?.62f:null);
            case "getStatus" -> stub(FleetMemberStatusAPI.class,(s,x)->switch(s){ case "getNumStatuses" -> 1; case "getHullFraction" -> .83f; default -> null; });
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
        assert path.startsWith("mods/Black Box Files/Files for Modders/") && path.contains(" - "+bundle.title()+" - ");
        String prefix=path.substring("mods/".length());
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
        var preferences=new ArrayList<String>();
        var mods=new HashSet<String>();
        Global.setSettings(stub(SettingsAPI.class,(k,a)->switch(k) {
            case "getModManager" -> stub(ModManagerAPI.class,(s,x)->s.equals("isModEnabled") && mods.contains(x[0]));
            case "writeJSONToCommon" -> preferences.add(a[1].toString());
            case "writeTextFileToCommon" -> {
                if (Tests.readOnlyMods && ((String)a[0]).startsWith(ExportFiles.MODDING)) throw new SecurityException("Read-only mods");
                yield saved.put((String)a[0],(String)a[1]);
            }
            case "fileExistsInCommon" -> saved.containsKey(a[0]) || saved.keySet().stream().anyMatch(f->f.startsWith(a[0]+"/"));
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
        checkMenu(fleet,player,saved,mods);
        assert preferences.size()==1 && new JSONObject(preferences.get(0)).getBoolean("aero_black_box.cleared");
        checkGreetings(preferences);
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
        System.out.println("Fleet saves, imports and exports passed, with modules, officers and a command shuttle.");
    }

    public static void checkFilesOnDisk(CombatResult combat) throws Exception {
        var saves=Path.of(System.getProperty("com.fs.starfarer.settings.paths.saves"));
        var root=saves.resolve("common");
        var mods=saves.getParent().resolve("mods");
        var installed=Files.createDirectories(mods.resolve("Black Box - 0.7.0"));
        Files.copy(Path.of("mod_info.json"),installed.resolve("mod_info.json"));
        Files.writeString(mods.resolve("enabled_mods.json"),"{\"enabledMods\":[\"aero_black_box\"]}");
        System.setProperty("com.fs.starfarer.settings.paths.mods",mods.toString());
        // RC10's mod manager reads the enabled list through the launcher's absolute path loader.
        com.fs.util.C.Ó00000().Õ00000();
        var factory=Arrays.stream(StarfarerSettings.class.getMethods())
                .filter(m->m.getReturnType()==SettingsAPI.class && m.getParameterCount()==0).findFirst().orElseThrow();
        var settings=(SettingsAPI)factory.invoke(null);
        Global.setSettings(settings);
        var fleet=Tests.fleet(false);
        fleet.getFleetData().addFleetMember(member("Echo",variant(variant(null)),null,false));
        var export=new FleetExport(fleet,player());
        var exports=mods.resolve("Black Box Files");
        assert ExportFiles.modsDirectory("D:\\Games\\mods\\Black Box-0.7.0").equals("D:\\Games\\mods\\");
        // A file in the way prevents RC10 from creating either subfolder.
        Files.writeString(exports,"blocked");
        var archive=export.build("Echo",Mode.SAVE,null);
        try {
            SavedFleets.save("Echo",archive,1);
            throw new AssertionError("A blocked fleet library should not split across two locations");
        } catch (java.io.IOException expected) {
            assert expected.getMessage().contains("mods/Black Box Files/Saved Fleets/"):expected;
        }
        assert !Files.exists(root.resolve("Black Box/Fleets")) && !Files.exists(root.resolve("Black Box Files"));
        var blocked=export.build("Blocked",Mode.CREW,null);
        String backup=blocked.export();
        assert backup.startsWith("saves/common/Black Box/Exports/"):backup;
        for (String file:blocked.files().keySet()) assert Files.isRegularFile(saves.getParent().resolve(backup+file));
        var fallback=ExportFiles.reports(1234,"Unavailable");
        fallback.write("DCR/001.tsv","fight");
        assert fallback.location().startsWith("saves/common/Black Box/Reports/"):fallback.location();
        var duplicate=ExportFiles.reports(1234,"Unavailable");
        duplicate.write("DCR/001.tsv","other fight");
        assert duplicate.path().equals(fallback.path().substring(0,fallback.path().length()-1)+" (2)/");
        assert Files.readString(exports).equals("blocked");
        Files.delete(exports);
        fallback.write("Data/batch.tsv","summary");
        fallback.write("Report.html","report");
        assert !Files.exists(exports);
        var common=root.resolve(fallback.path());
        assert Files.readString(common.resolve("DCR/001.tsv")).equals("fight");
        assert Files.readString(common.resolve("Data/batch.tsv")).equals("summary");
        assert Files.readString(common.resolve("Report.html")).equals("report");
        for (var mode:List.of(Mode.VARIANTS,Mode.CREW,Mode.DIABLE)) {
            var bundle=export.build("Test",mode,export.vacant.get(0));
            var folder=saves.getParent().resolve(bundle.export());
            assert folder.getParent().equals(exports.resolve("Files for Modders")):folder;
            assert folder.toString().contains(" - Test - "+switch(mode) {
                case VARIANTS -> "Variants";
                case CREW -> "Fleet + officers";
                case DIABLE -> "Diable";
                default -> throw new AssertionError(mode);
            });
            for (String name:bundle.files().keySet()) {
                var file=folder.resolve(name);
                String text=Files.readString(file);
                if (name.endsWith(".csv")) assert text.equals(bundle.files().get(name));
                else assert new JSONObject(text).length()>0;
                assert !Files.exists(folder.resolve(name+".data"));
            }
        }
        assert !Files.exists(root.resolve("Black Box Files"));
        assert !Files.exists(installed.resolve("Exports"));
        var output=ExportFiles.fleet(1234,"Test - Variants");
        String firstExport=output.path();
        output.write("part.variant","{}");
        assert ExportFiles.fleet(1234,"Test - Variants").path()
                .equals(firstExport.substring(0,firstExport.length()-1)+" (2)/");
        try (var files=Files.walk(exports)) {
            assert files.filter(Files::isRegularFile).allMatch(p->p.toString().matches(".*\\.(variant|json|csv)"));
        }
        // An ordinary game write with the same name must still go to saves/common.
        settings.writeTextFileToCommon(firstExport+"part.variant","normal");
        assert Files.readString(root.resolve(firstExport+"part.variant.data")).equals("normal");
        assert Files.readString(mods.resolve(firstExport+"part.variant")).equals("{}");
        var batch=ExportFiles.reports(1234,"Campaign fleet vs The Answer");
        String folder=batch.path();
        assert folder.startsWith("Black Box Files/Battle Reports/") && !Files.exists(mods.resolve(folder));
        assert !Files.exists(root.resolve(folder));
        String report=folder+"Data/batch.tsv";
        batch.write("Data/batch.tsv","first");
        batch.write("Data/batch.tsv","second");
        assert Files.readString(mods.resolve(report)).equals("second") && !Files.exists(root.resolve(report));
        assert !settings.fileExistsInCommon(report);
        assert ExportFiles.exists(report);
        assert ExportFiles.reports(1234,"Campaign fleet vs The Answer").path().equals(folder.substring(0,folder.length()-1)+" (2)/");
        // RC10 logs a failed rename and returns normally. Force it to leave the temporary file.
        var target=Files.createDirectories(mods.resolve(folder+"Data/stuck.tsv"));
        Files.writeString(target.resolve("keep"),"existing");
        try {
            batch.write("Data/stuck.tsv","new");
            throw new AssertionError("A failed rename was reported as a successful write");
        } catch (java.io.IOException expected) {
            assert expected.getMessage().contains("stuck.tsv");
            assert Files.readString(target.resolveSibling("stuck.tsv.inprogress")).equals("new");
            assert Files.readString(target.resolve("keep")).equals("existing");
            assert batch.path().equals(folder);
        }
        // Let RC10 resolve this mod's assets just as it would under the launcher.
        com.fs.util.C.Ó00000().Õ00000(Path.of("").toAbsolutePath().toString());
        var sample=new BatchReport(new BatchReport.Setup(1234,"Campaign fleet","The Answer",1,400,2,"Off",false,false));
        var html=new HtmlReport(sample);
        sample.add(BatchReport.Fight.of(true,60,new FleetStats[]{new FleetStats(),new FleetStats()}));
        sample.recordSettings(combat,new String[2],30,false);
        String page=html.render();
        batch.write("Report.html",page);
        assert Files.readString(mods.resolve(folder+"Report.html")).equals(page);
        for (String name:List.of("Black Box/Fleets/test","Other/report.tsv",report)) {
            settings.writeTextFileToCommon(name,"normal");
            assert Files.readString(root.resolve(name+".data")).equals("normal");
        }
        ExportFiles.prepareImports();
        var incoming=exports.resolve("Imported Fleets");
        try (var files=Files.list(incoming)) { assert files.findAny().isEmpty(); }
        var dir=exports.resolve("Saved Fleets");
        var catalog=dir.resolve("Fleet Index.json");
        String first=SavedFleets.save("Echo",archive,1).name();
        String second=SavedFleets.save("Echo",archive,1).name();
        Files.move(catalog,dir.resolve("Fleet Index.json.inprogress"));
        SavedFleets.refresh();
        assert Opponents.find(Opponents.Category.SAVED,"Echo").size()==2;
        String third=SavedFleets.save("Echo",archive,1).name();
        assert third.equals("bb_echo_3");
        var selection=new SavedFleets.Selection("saved/"+second);
        var secondFile=dir.resolve(second+".data");
        String secondText=Files.readString(secondFile);
        Files.writeString(secondFile,Files.readString(dir.resolve(third+".data")));
        try { selection.confirm(); throw new AssertionError("Deleted a changed file"); }
        catch (java.io.IOException expected) { assert expected.getMessage().contains("changed"); }
        assert Files.exists(secondFile);
        Files.writeString(secondFile,secondText);
        new SavedFleets.Selection("saved/"+second).confirm();
        assert Files.exists(dir.resolve(first+".data"));
        assert !Files.exists(secondFile);
        var index=new JSONObject(Files.readString(catalog));
        assert index.has(first) && !index.has(second) && index.has(third);

        // A sender picked the same name. Import, reopen and delete only their version.
        var local=dir.resolve(first+".data");
        String original=Files.readString(local);
        var received=incoming.resolve(first+".data");
        Files.writeString(received,new JSONObject(original).put("sender","Test").toString());
        ExportFiles.prepareImports();
        SavedFleets.addFile(first+".data");
        try {
            SavedFleets.addFile("BB_ECHO.data");
            throw new AssertionError("Imported the same file twice");
        } catch (java.io.IOException expected) { assert expected.getMessage().contains("Already listed"); }
        SavedFleets.refresh();
        String imported="saved/imported/"+first;
        assert Opponents.label(imported).equals("Echo (2)") && Opponents.label("saved/"+first).equals("Echo");
        var other=new SavedFleets.Selection(imported);
        assert other.location().equals("mods/Black Box Files/Imported Fleets/bb_echo.data");
        assert Files.readString(local).equals(original);
        assert !settings.fileExistsInCommon(ExportFiles.IMPORTED+first);
        assert settings.readTextFileFromCommon(ExportFiles.IMPORTED+first).isEmpty();
        other.confirm();
        assert !Files.exists(received) && Files.readString(local).equals(original);
        assert new JSONObject(Files.readString(catalog)).length()==2;
        assert !Files.exists(root.resolve("Black Box Files/Saved Fleets"));
        assert !Files.exists(root.resolve("Black Box Files/Imported Fleets"));
        assert !Files.exists(root.resolve("Black Box/Fleets/index.data"));
        assert !Files.exists(root.resolve("Black Box/Fleets/"+first+".data"));
        try (var files=Files.list(dir)) {
            assert files.map(p->p.getFileName().toString()).sorted().toList()
                    .equals(List.of("Fleet Index.json","bb_echo.data","bb_echo_3.data"));
        }
        String dcr=CombatDataExporter.export(List.of(combat)).location;
        assert dcr.endsWith(".tsv") && Files.size(saves.getParent().resolve(dcr))>0:dcr;
        checkDcrLimit(saves);
        BatchHistoryTests.run(root);
        System.out.println("Direct fleet files, batch updates, DCR reports and ordinary .data writes passed.");
    }

    private static void checkDcrLimit(Path saves) throws Exception {
        var raw=new DamageDetectorResult();
        raw.combatId="bbsize";
        raw.combatDurationSeconds=60;
        raw.damages=new Damage[0];
        var output=ExportFiles.reports(1234,"Limit");
        String stem="mods/"+output.path()+"DCR/001";
        String row="bbsize\tPlayer\tFleet\tAll\t\t\tDirect launchers\t7\t0\t0\t0\t12.5\t3\t\t\t0\r\n";
        String micros=row.repeat((ExportFileWrite.GAME_LIMIT-8192)/row.length());
        blackbox.dcr.CampaignReportTests.capture("bbsize",micros,"");
        var fight=new BlackBoxResult(raw,"Test","Fleet",List.of(),output,"DCR/001");
        fight.engagementEndTime=1234567000L;
        List<CombatResult> results=List.of(fight);
        fight.fleetName+="X".repeat(ExportFileWrite.GAME_LIMIT-ExportCheck.tsv(results).length());
        String exact=ExportCheck.tsv(results);
        assert exact.length()==ExportFileWrite.GAME_LIMIT && exact.endsWith(micros);
        String single=CombatDataExporter.export(results).location;
        assert single.equals(stem+".tsv");
        assert Files.readString(saves.getParent().resolve(single)).equals(exact);

        fight.fleetName+="X";
        String over=ExportCheck.tsv(results);
        assert over.length()==ExportFileWrite.GAME_LIMIT+1 && over.endsWith(micros);
        var split=CombatDataExporter.export(results);
        assert split.location.equals(stem+"_part001.tsv through part002");
        String first=Files.readString(saves.getParent().resolve(stem+"_part001.tsv"));
        String last=Files.readString(saves.getParent().resolve(stem+"_part002.tsv"));
        assert first.endsWith("\r\n") && (first+last).equals(over);
        assert Files.readString(saves.getParent().resolve(single)).equals(exact);
    }

    private static void checkGreetings(List<String> preferences) throws Exception {
        // Simulate a fresh install and reload the snapshot captured by the settings stub.
        SharedSettings.unset("aero_black_box.cleared");
        SharedSettings.setBoolean("other_setting",true);
        var greetings=new MenuGreetings(new Random(124));
        String intro=greetings.onOpen();
        assert intro.equals("< you have been cleared to conduct/undergo/partake. >");
        var cycle=new HashSet<String>();
        cycle.add(intro);
        String last=intro;
        for (int round=0;round<100;round++) {
            for (int i=cycle.size();i<12;i++) {
                String line=i%2==0?greetings.onOpen():greetings.onReturn();
                assert line!=null && !line.isBlank() && !line.equals(last) && cycle.add(line) : line;
                last=line;
            }
            assert cycle.contains(intro);
            cycle.clear();
        }
        assert preferences.size()==2;
        var saved=new JSONObject(preferences.get(1));
        var settings=Global.getSettings();
        SharedSettings.unset("aero_black_box.cleared");
        SharedSettings.unset("other_setting");
        Global.setSettings(stub(SettingsAPI.class,(k,a)->switch(k) {
            case "fileExistsInCommon" -> SharedSettings.SETTINGS_DATA_FILE.equals(a[0]);
            case "readJSONFromCommon" -> saved;
            default -> null;
        }));
        try { SharedSettings.loadIfNeeded(); }
        finally { Global.setSettings(settings); }
        assert SharedSettings.optBoolean("other_setting",false);
        var reopened=new MenuGreetings(new Random(123));
        assert reopened.onOpen().equals(new MenuGreetings(new Random(123)).onReturn());
        assert preferences.size()==2;
    }

    static void checkMenu(CampaignFleetAPI fleet,PersonAPI player,Map<String,String> saved,Set<String> mods) throws Exception {
        Global.setSector(stub(SectorAPI.class,(k,a)->switch(k) {
            case "getPlayerFleet" -> fleet;
            case "getPlayerPerson" -> player;
            default -> null;
        }));
        var choices=new ArrayList<Object>();
        var labels=new ArrayList<String>();
        var options=stub(OptionPanelAPI.class,(k,a)->{
            if (k.equals("addOption")) {
                choices.add(a[1]);
                labels.add((String)a[0]);
                if ("export/save".equals(a[1])) assert a.length==4 && a[2] instanceof java.awt.Color;
            }
            if (k.equals("clearOptions")) { choices.clear(); labels.clear(); }
            return null;
        });
        var field=stub(TextFieldAPI.class,(k,a)->k.equals("getText")?"Signal Lost":null);
        var tooltip=stub(TooltipMakerAPI.class,(k,a)->k.equals("addTextField")?field:null);
        var italics=new ArrayList<String>();
        var screen=new Tests.PickerScreen();
        var text=Tests.pickerText(tooltip,italics,screen);
        var dialog=new BlackBoxDialog();
        var interaction=stub(InteractionDialogAPI.class,(k,a)->switch(k) {
            case "getTextPanel" -> text;
            case "getOptionPanel" -> options;
            case "getVisualPanel" -> stub(VisualPanelAPI.class,(s,x)->null);
            default -> null;
        });
        dialog.init(interaction);
        String intro="< you have been cleared to conduct/undergo/partake. >";
        assert italics.equals(List.of(intro));
        var standard=List.of("export/save","export/variants","import","export/crew","categories");
        dialog.optionSelected("","export/open");
        assert choices.equals(standard) && !screen.text().contains("Diable");
        assert screen.text().contains("mods/Black Box Files/Files for Modders/");
        var luna=new JSONUtils.CommonDataJSONObject("test");
        luna.put("afo_deployAll",true).put("bb_showDiableExport",false);
        LunaSettingsLoader.INSTANCE.setHasLoaded(true);
        LunaSettingsLoader.getSettings().put("aero_black_box",luna);
        mods.add("lunalib");
        dialog.optionSelected("","export/back");
        assert choices.equals(standard) && !screen.text().contains("Diable");
        assert blackbox.observer.FleetObserver.deployAllFor(null);
        luna.put("bb_showDiableExport",true);
        dialog.optionSelected("","export/back");
        assert screen.text().contains("Diable export");
        for(String choice:List.of("crew","back","diable","seat/1","back","variants")) {
            assert choices.contains("export/"+choice):choices;
            dialog.optionSelected("","export/"+choice);
            if (choices.contains("export/back") && choices.contains("categories"))
                assert screen.text().contains("mods/Black Box Files/Files for Modders/") && !screen.text().contains("saves/common/");
        }
        assert saved.keySet().stream().allMatch(s->s.startsWith("Black Box Files/Files for Modders/") &&
                (s.endsWith(".variant") || s.endsWith(".json") || s.endsWith(".csv"))):saved.keySet();
        assert saved.keySet().stream().map(s->s.split("/")[2]).distinct().count()==3;
        assert saved.keySet().stream().filter(s->s.endsWith("/Source/officers.json")).count()==2;
        assert saved.keySet().stream().anyMatch(s->s.endsWith("/Handcrafted/rule-row.csv"));
        assert choices.contains("categories") && BlackBox.batch==null;
        dialog.optionSelected("","export/back");
        Tests.readOnlyMods=true;
        try { dialog.optionSelected("","export/variants"); }
        finally { Tests.readOnlyMods=false; }
        assert screen.text().contains("saves/common/Black Box/Exports/") && screen.text().contains("couldn't write");
        assert saved.keySet().stream().anyMatch(s->s.startsWith("Black Box/Exports/") && s.endsWith(".variant"));
        italics.clear();
        dialog.optionSelected("","categories");
        assert italics.size()==1 && !italics.contains(intro);
        dialog=new BlackBoxDialog();
        dialog.init(interaction);
        assert italics.size()==2 && !italics.contains(intro) && !italics.get(0).equals(italics.get(1));
        italics.clear();
        dialog.optionSelected("","export/open");
        assert choices.equals(List.of("export/save","export/variants","import","export/crew","export/diable","categories")):choices;
        assert labels.equals(List.of("Save fleet in Black Box","Export variants only","Import Black Box Fleet by filename...",
                "Export fleet + officers","Diable export","Back")):labels;
        luna.put("bb_showDiableExport",false);
        dialog.optionSelected("","export/back");
        assert choices.equals(standard) && !screen.text().contains("Diable");
        mods.clear();
        assert !blackbox.observer.FleetObserver.deployAllFor(null);
        dialog.optionSelected("","export/save");
        assert saved.containsKey("Black Box Files/Saved Fleets/bb_signal_lost.data") : choices;
        assert screen.text().contains("mods/Black Box Files/Saved Fleets/") && !screen.text().contains("mods/Black Box Files/Files for Modders/");
        assert italics.equals(List.of("< you are now available for selection/elimination. >"));
        assert choices.equals(List.of("export/back","categories")):choices;
        assert labels.equals(List.of("Back to exports","Main menu")):labels;
        dialog.optionSelected("","categories");
        assert choices.contains(Opponents.Category.SAVED);
        dialog.optionSelected("",Opponents.Category.SAVED);
        assert choices.contains("job/saved/bb_signal_lost");
        // The user can move the file while the list is open.
        saved.remove("Black Box Files/Saved Fleets/bb_signal_lost.data");
        dialog.optionSelected("","job/saved/bb_signal_lost");
        assert choices.equals(List.of("browse")) && BlackBox.batch==null;
        dialog.optionSelected("","browse");
        assert !choices.contains("job/saved/bb_signal_lost") && !choices.contains("import");
        String[] input={""};
        var buttons=new HashSet<Object>();
        var menu=Tests.picker(buttons,new HashSet<>(),input);
        menu.optionSelected("","export/open");
        input[0]="Halfway through a refit";
        menu.optionSelected("","import");
        assert buttons.equals(Set.of("import/add","export/back"));
        input[0]="not a fleet";
        menu.optionSelected("","export/back");
        assert input[0].equals("Halfway through a refit");
    }
}
