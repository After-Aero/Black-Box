package blackbox;

import com.fs.starfarer.api.*;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.CommoditySpecAPI;
import com.fs.starfarer.api.characters.*;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.fleet.*;
import com.fs.starfarer.api.loading.*;
import java.io.IOException;
import java.util.*;

import static blackbox.Tests.stub;

final class SavedFleetTests {
    private static ShipVariantAPI empty(String id,ShipHullSpecAPI hull) {
        var modules=new HashMap<String,ShipVariantAPI>();
        var guns=new HashMap<String,String>();
        var groups=new ArrayList<WeaponGroupSpec>();
        var builtIns=new LinkedHashSet<String>();
        var sMods=new LinkedHashSet<String>();
        var wings=new ArrayList<String>();
        int[] caps={0};
        return stub(ShipVariantAPI.class,(k,a)->switch(k) {
            case "getHullVariantId" -> id;
            case "getHullSpec" -> hull;
            case "getSlot" -> stub(WeaponSlotAPI.class,(s,x)->null);
            case "setModuleVariant" -> modules.put((String)a[0],(ShipVariantAPI)a[1]);
            case "getModuleVariant" -> modules.get(a[0]);
            case "addWeapon" -> guns.put((String)a[0],(String)a[1]);
            case "getWeaponId" -> guns.get(a[0]);
            case "getFittedWeaponSlots" -> guns.keySet();
            case "addWeaponGroup" -> groups.add((WeaponGroupSpec)a[0]);
            case "getWeaponGroups" -> groups;
            case "getSModdedBuiltIns" -> builtIns;
            case "getSMods" -> sMods;
            case "addPermaMod" -> a.length==2 && (boolean)a[1] && sMods.add((String)a[0]);
            case "setWingId" -> { wings.add((String)a[1]); yield null; }
            case "getWings" -> wings;
            case "getNumFluxCapacitors" -> caps[0];
            case "setNumFluxCapacitors" -> caps[0]=(int)a[0];
            case "clone" -> Tests.variant(id);
            default -> null;
        });
    }

    private static FleetMemberAPI member(ShipVariantAPI fit) {
        String[] name={""};
        float[] cr={0},hp={0};
        var tracker=stub(RepairTrackerAPI.class,(s,x)->switch(s) {
            case "getBaseCR" -> cr[0];
            case "setCR" -> cr[0]=(float)x[0];
            default -> null;
        });
        var status=stub(FleetMemberStatusAPI.class,(s,x)->switch(s) {
            case "getHullFraction" -> hp[0];
            case "getNumStatuses" -> 1;
            case "setHullFraction" -> hp[0]=(float)x[1];
            default -> null;
        });
        boolean[] flag={false};
        PersonAPI[] captain={null};
        String id="saved"+(++Tests.ids);
        return stub(FleetMemberAPI.class,(k,a)->switch(k) {
            case "getShipName" -> name[0];
            case "setShipName" -> name[0]=(String)a[0];
            case "getVariant" -> fit;
            case "getHullSpec" -> fit.getHullSpec();
            case "getId" -> id;
            case "getType" -> FleetMemberType.SHIP;
            case "getCaptain" -> captain[0];
            case "setCaptain" -> captain[0]=(PersonAPI)a[0];
            case "getRepairTracker" -> tracker;
            case "getStatus" -> status;
            case "isFlagship" -> flag[0];
            case "setFlagship" -> flag[0]=(boolean)a[0];
            case "canBeDeployedForCombat" -> true;
            default -> null;
        });
    }

    private static FleetMemberAPI damaged(ShipVariantAPI fit,int size) {
        float[] hull={1f,1f};
        boolean[] detached=new boolean[2],lost=new boolean[2];
        float[][][] cells=new float[2][][];
        var status=stub(FleetMemberStatusAPI.class,(k,a)->switch(k) {
            case "getNumStatuses" -> 1+fit.getModuleSlots().size();
            case "getHullFraction" -> a==null?(hull[0]+hull[1])/2:hull[(int)a[0]];
            case "setHullFraction" -> hull[(int)a[0]]=(float)a[1];
            case "getArmorCellFractions" -> cells[(int)a[0]];
            case "disable" -> {
                Arrays.fill(hull,0);
                for (int i=0;i<2;i++) cells[i]=new float[size][3];
                yield null;
            }
            case "setDetached" -> detached[(int)a[0]]=(boolean)a[1];
            case "setPermaDetached" -> lost[(int)a[0]]=(boolean)a[1];
            case "isDetached" -> detached[(int)a[0]];
            case "isPermaDetached" -> lost[(int)a[0]];
            default -> null;
        });
        return stub(FleetMemberAPI.class,(k,a)->switch(k) {
            case "getVariant" -> fit;
            case "getStatus" -> status;
            default -> null;
        });
    }

    private static void condition() throws Exception {
        for (var fit:List.of(ExportTests.variant(null),ExportTests.variant(ExportTests.variant(null)))) {
            var original=damaged(fit,2);
            var source=original.getStatus();
            source.disable();
            source.setHullFraction(0,1f);
            source.getArmorCellFractions(0)[1][2]=.253f;
            source.setDetached(1,true);
            source.setPermaDetached(1,true);
            var template=damaged(fit,2);
            ShipCondition.copy(original,template);
            var data=new LinkedHashMap<String,Object>();
            ShipCondition.save(template,data);
            var saved=new org.json.JSONObject(new org.json.JSONObject(data).toString());
            var loaded=damaged(fit,2);
            ShipCondition.restore(loaded,saved);
            var launched=damaged(fit,2);
            ShipCondition.copy(loaded,launched);
            for (var member:List.of(template,loaded,launched)) {
                var status=member.getStatus();
                assert status.getHullFraction(0)==1f && status.getArmorCellFractions(0)[1][2]==.253f;
                if (status.getNumStatuses()>1)
                    assert status.getHullFraction(1)==0 && status.isDetached(1) && status.isPermaDetached(1);
                status.getArmorCellFractions(0)[1][2]=0f;
            }
            assert source.getArmorCellFractions(0)[1][2]==.253f;
            try { ShipCondition.restore(damaged(fit,3),saved); throw new AssertionError(); }
            catch (IllegalArgumentException ex) { assert ex.getMessage().contains("Armor grid"); }
        }
    }

    static void run() throws Exception {
        condition();
        var fleet=Tests.fleet(false);
        var admiral=ExportTests.player();
        var core=AdversaryTests.pilot();
        core.setAICoreId("alpha_core");
        core.setPersonality("reckless");
        core.getStats().setSkillLevel("helmsmanship",2);
        var fit=ExportTests.variant(ExportTests.variant(null));
        var data=fleet.getFleetData();
        data.addFleetMember(ExportTests.member("Boss",fit,admiral,false));
        data.addFleetMember(ExportTests.member("Echo",fit,core,false));
        data.addFleetMember(ExportTests.member("Echo",fit,null,false));
        data.addFleetMember(ExportTests.member("Reserve",fit,null,true));
        Tests.setup(fleet);
        var export=new FleetExport(fleet,admiral);
        var pack=export.build("Test fleet",FleetExport.Mode.SAVE,export.flagship);
        assert SavedFleets.save("Test fleet",pack,3).name().equals("bb_test_fleet");
        assert SavedFleets.save("Test fleet",pack,3).name().equals("bb_test_fleet_2");
        String json=Tests.files.get(ExportFiles.SAVED+"bb_test_fleet.data");
        assert new org.json.JSONObject(json).getString("format").equals(SavedFleets.FORMAT);

        SavedFleets.refresh();
        assert Opponents.find(Opponents.Category.SAVED,"test fleet").size()==2;
        assert SavedFleets.save("Test fleet",pack,3).name().equals("bb_test_fleet_3");
        assert Tests.files.containsKey("Black Box Files/Saved Fleets/bb_test_fleet_3.data");
        SavedFleets.refresh();
        assert Opponents.find(Opponents.Category.SAVED,"test fleet").size()==3;
        var deletion=new SavedFleets.Selection("saved/bb_test_fleet_2");
        String second=ExportFiles.SAVED+"bb_test_fleet_2.data";
        String secondText=Tests.files.get(second);
        assert new org.json.JSONObject(secondText).getString("name").equals("Test fleet (2)");
        Tests.files.put(second,secondText+" ");
        try { deletion.confirm(); throw new AssertionError("Replaced file deleted"); }
        catch (IOException expected) { assert expected.getMessage().contains("changed"); }
        Tests.files.put(second,secondText);
        // The game can return normally without deleting a read-only file.
        try { deletion.confirm(); throw new AssertionError("Failed deletion reported success"); }
        catch (IOException expected) { assert expected.getMessage().contains("Couldn't delete"); }
        SavedFleets.refresh();
        assert Opponents.find(Opponents.Category.SAVED,"test fleet").size()==3;
        for (String invalid:List.of("saved/index","saved/../bb_test_fleet","saved/imported/../bb_test_fleet",
                "saved/imported/imported/name","patrol/knights")) {
            try { new SavedFleets.Selection(invalid); throw new AssertionError(invalid); }
            catch (IOException expected) {}
        }

        // An older fleet copied into the new folder keeps its original ID.
        var old=new org.json.JSONObject(json).put("format","fleet-legacy-save-1").put("id","tt_old");
        Tests.files.put(ExportFiles.IMPORTED+"tt_old.data",old.toString());
        SavedFleets.addFile("tt_old.data");
        SavedFleets.refresh();
        assert Opponents.find(Opponents.Category.SAVED,"tt_old").equals(List.of("saved/imported/tt_old"));
        Tests.files.put(ExportFiles.IMPORTED+"export.data",new org.json.JSONObject(json).put("format","black-box-1").toString());
        try { SavedFleets.addFile("export.data"); throw new AssertionError(); }
        catch (IOException expected) {}
        for (String name:List.of("bb_test_fleet (1)","bb_test_fleet 2","bb_test_fleet copy")) {
            Tests.files.put(ExportFiles.IMPORTED+name+".data",json);
            assert SavedFleets.addFile(name+".data").equals(name);
        }

        SavedFleets.refresh();
        var names=new HashSet<String>();
        for (var key:Opponents.find(Opponents.Category.SAVED,"test fleet")) assert names.add(Opponents.label(key));
        String longName="A".repeat(55)+"\uD801\uDC00"+"BBB";
        var longPack=export.build(longName,FleetExport.Mode.SAVE,export.flagship);
        SavedFleets.save(longName,longPack,3);
        var duplicate=SavedFleets.save(longName,longPack,3);
        assert duplicate.title().equals("A".repeat(55)+" (2)");
        assert new SavedFleets.Selection("saved/"+duplicate.name()).title.equals(duplicate.title());

        // Only a single .data file follows the fleet to another installation.
        Tests.files.clear();
        Tests.files.put(ExportFiles.IMPORTED+"shared.data",json);
        Tests.setup(Tests.fleet(false));
        SavedFleets.refresh();
        assert Opponents.find(Opponents.Category.SAVED,"").isEmpty();
        try { SavedFleets.addFile("../elsewhere"); throw new AssertionError(); }
        catch (IOException expected) {}
        String[] input={""};
        var buttons=new LinkedHashSet<Object>();
        var screen=new Tests.PickerScreen();
        var menu=Tests.picker(buttons,new HashSet<>(),input,screen);
        menu.optionSelected("","export/open");
        assert buttons.equals(Set.of("import","categories"));
        menu.optionSelected("","import");
        assert screen.text().contains("mods/Black Box Files/Imported Fleets/") && screen.text().contains("[Imported]");
        input[0]="shared.data";
        menu.optionSelected("","import/add");
        assert buttons.equals(Set.of("search","job/saved/imported/shared","categories")):buttons;
        assert input[0].equals("shared") && screen.text().contains("Imported shared.data");
        String id="saved/imported/shared";
        assert Opponents.find(Opponents.Category.SAVED,"test FLEET").equals(List.of(id));
        Tests.setup(Tests.fleet(true));
        boolean[] missing={true};
        Global.setFactory(stub(FactoryAPI.class,(k,a)->switch(k) {
            case "createEmptyFleet" -> Tests.fleet(false);
            case "createPerson" -> AdversaryTests.pilot();
            case "createFleetMember" -> member((ShipVariantAPI)a[1]);
            default -> null;
        }));
        Global.setSettings(stub(SettingsAPI.class,(k,a)->switch(k) {
            case "fileExistsInCommon" -> Tests.files.containsKey(a[0]);
            case "readTextFileFromCommon" -> Tests.files.get(a[0]);
            case "writeTextFileToCommon" -> Tests.files.put((String)a[0],(String)a[1]);
            case "deleteTextFileFromCommon" -> Tests.files.remove(a[0]);
            case "getHullSpec" -> stub(ShipHullSpecAPI.class,(s,x)->s.equals("getHullId")?a[0]:null);
            case "createEmptyVariant" -> empty((String)a[0],(ShipHullSpecAPI)a[1]);
            case "getHullModSpec" -> stub(HullModSpecAPI.class,(s,x)->null);
            case "getWeaponSpec" -> missing[0]?null:stub(WeaponSpecAPI.class,(s,x)->null);
            case "getFighterWingSpec" -> stub(FighterWingSpecAPI.class,(s,x)->null);
            case "getSkillSpec" -> stub(SkillSpecAPI.class,(s,x)->null);
            case "getPersonaltySpec" -> stub(PersonalityAPI.class,(s,x)->null);
            case "getCommoditySpec" -> stub(CommoditySpecAPI.class,(s,x)->null);
            case "getModManager" -> stub(ModManagerAPI.class,(s,x)->null);
            default -> null;
        }));
        try { Opponents.snapshot(id); throw new AssertionError(); }
        catch (IllegalArgumentException expected) { assert expected.getMessage().contains("banishsmall"):expected; }
        menu.optionSelected("","job/"+id);
        assert buttons.contains("delete/"+id);
        menu.optionSelected("","delete/"+id);
        assert "browse".equals(screen.escape);
        menu.optionSelected("",screen.escape);
        assert buttons.contains("job/"+id);
        missing[0]=false;
        var copy=FleetChoice.prepare(id);
        assert copy.label().equals("Test fleet");
        var loaded=copy.fleets().get(0);
        var ships=loaded.getFleetData().getMembersListCopy();
        assert ships.size()==3 && loaded.getCommander()!=admiral;
        assert ships.get(0).getCaptain()==loaded.getCommander() && ships.get(0).isFlagship();
        assert loaded.getCommanderStats().getSkillLevel("gunnery_implants")==2;
        assert loaded.getCommanderStats().getLevel()==15;
        assert ships.get(1).getCaptain().getAICoreId().equals("alpha_core");
        assert ships.get(1).getCaptain().getStats().getSkillLevel("helmsmanship")==2;
        assert ships.get(1).getCaptain().getPersonalityAPI().getId().equals("reckless");
        assert ships.get(1).getShipName().equals("Echo") && ships.get(2).getShipName().equals("Echo");
        assert ships.get(2).getCaptain()==null && !ships.get(2).isFlagship();
        assert ships.get(2).getRepairTracker().getBaseCR()==.62f && ships.get(2).getStatus().getHullFraction()==.83f;
        var v=ships.get(0).getVariant();
        assert v.getNumFluxCapacitors()==10 && v.getWings().equals(List.of("","wing"));
        assert v.getModuleVariant("arm").getWeaponId("WS001").equals("diableavionics_banishsmall");
        assert v.getSMods().contains("enhanced") && v.getSModdedBuiltIns().contains("enhanced");
        assert v.getWeaponGroups().get(0).getType()==WeaponGroupType.ALTERNATING;
        assert v.getWeaponGroups().get(0).isAutofireOnByDefault();

        new SwapTests().compare(id,loaded);
        menu.optionSelected("",Opponents.Category.SAVED);
        menu.optionSelected("","job/"+id);
        assert !buttons.contains("fleet/again") && buttons.contains("fleet/battle");
        assert screen.text().contains("Test fleet [Imported]");
        menu.optionSelected("","fleet/battle");
        assert buttons.contains("start") && !buttons.contains("reroll");
        assert screen.text().contains("fully crewed") && screen.text().contains("base CR") && screen.text().contains("[Imported]");
        menu.optionSelected("","fleet/view");
        assert buttons.containsAll(List.of("fleet/simulate","fleet/confirm"));
        menu.optionSelected("","fleet/simulate");
        assert buttons.contains("fleet/clear") && screen.text().contains("Test fleet [Imported]");
        var batch=new Batch(FleetChoice.prepare(id),20,2,false,false,ObjectiveLayout.RANDOM,copy,false);
        assert !batch.report.output.path().contains("[Imported]");
        for (int i=0;i<20;i++) {
            batch.completed=i;
            batch.launch(stub(InteractionDialogAPI.class,(k,a)->null));
            var left=batch.context.getPlayerFleet();
            var right=batch.context.getOtherFleet();
            assert left!=right && left.getCommander()!=right.getCommander();
            assert left.getFleetData().getMembersListCopy().size()==3;
            assert right.getFleetData().getMembersListCopy().size()==3;
            right.getFleetData().removeFleetMember(right.getFlagship());
        }
        assert loaded.getFleetData().getMembersListCopy().size()==3;
        for (int i=0;i<10;i++) {
            var saved=SavedFleets.save("Test fleet",pack,3);
            assert saved.title().equals("Test fleet ("+(i+2)+")");
        }
        menu.optionSelected("",Opponents.Category.SAVED);
        menu.optionSelected("","next");
        assert buttons.size()==9 && buttons.containsAll(List.of("prev","next","search","categories"));
        assert !buttons.contains("import");
        menu.optionSelected("","next");
        assert buttons.contains("job/saved/bb_test_fleet_9"):buttons;
        menu.optionSelected("","job/saved/bb_test_fleet_9");
        String ninth=ExportFiles.SAVED+"bb_test_fleet_9.data";
        String originalNinth=Tests.files.put(ninth,json);
        menu.optionSelected("","delete/saved/bb_test_fleet_9");
        assert screen.text().contains("changed") && buttons.stream().noneMatch(SavedFleets.Selection.class::isInstance);
        assert Tests.files.get(ninth).equals(json);
        Tests.files.put(ninth,originalNinth);
        menu.optionSelected("","browse");
        menu.optionSelected("","job/saved/bb_test_fleet_9");
        menu.optionSelected("","delete/saved/bb_test_fleet_9");
        assert screen.text().contains("Test fleet (9)") && screen.text().contains("bb_test_fleet_9.data");
        assert "fleet/view".equals(screen.escape);
        menu.optionSelected("",screen.escape);
        assert buttons.contains("fleet/battle") && Tests.files.containsKey(ExportFiles.SAVED+"bb_test_fleet_9.data");
        menu.optionSelected("","delete/saved/bb_test_fleet_9");
        menu.optionSelected("",List.copyOf(buttons).get(1));
        assert screen.text().contains("Deleted bb_test_fleet_9.data.") && screen.text().contains("Page 2 of 2");
        assert !Tests.files.containsKey(ExportFiles.SAVED+"bb_test_fleet_9.data");
        assert Tests.files.get(ExportFiles.IMPORTED+"shared.data").equals(json);
        assert SavedFleets.save("Test fleet",pack,3).name().equals("bb_test_fleet_9");
        input[0]="shared";
        menu.optionSelected("","search");
        missing[0]=true;
        menu.optionSelected("","job/"+id);
        menu.optionSelected("","delete/"+id);
        assert screen.text().contains("You can still use this lineup");
        assert screen.text().contains("mods/Black Box Files/Imported Fleets/shared.data");
        menu.optionSelected("",List.copyOf(buttons).get(1));
        assert !Tests.files.containsKey(ExportFiles.IMPORTED+"shared.data");
        assert !buttons.contains("job/"+id) && input[0].equals("shared");
        menu.optionSelected("","categories");
        assert buttons.contains("fleet/clear");
        assert Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy().size()==1;
        System.out.println("Saved fleet round trip passed: import, deletion, missing mods, modules, CR, officers and 20 mirror matches.");
    }
}
