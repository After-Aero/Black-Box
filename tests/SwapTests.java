package blackbox;

import com.fs.starfarer.api.*;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.characters.*;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.fleet.*;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.loading.VariantSource;
import com.fs.starfarer.api.plugins.LevelupPlugin;
import java.util.*;
import static blackbox.Tests.stub;
import static blackbox.PlayerFleetSwap.skills;

final class SwapTests {
    final List<FleetMemberAPI> ships=new ArrayList<>();
    final List<OfficerDataAPI> officers=new ArrayList<>();
    final PersonAPI player=AdversaryTests.pilot();
    final Map<String,Object> persist=new HashMap<>(),memory=new HashMap<>();
    final FleetMemberAPI original=Tests.member(Tests.variant(),player);
    final PersonAPI reserve=AdversaryTests.pilot();
    final OfficerDataAPI originalData=officer(reserve);
    final ShipVariantAPI stockPod=shuttleHull();
    int crew=15;
    boolean fail;

    OfficerDataAPI officer(PersonAPI person) {
        boolean[] active={false};
        return stub(OfficerDataAPI.class,(k,a)->switch(k) {
            case "getPerson" -> person;
            case "isActivated" -> active[0];
            case "setActivated" -> active[0]=(boolean)a[0];
            default -> null;
        });
    }

    private static ShipVariantAPI shuttleHull() {
        VariantSource[] source={VariantSource.HULL};
        var tags=new HashSet<String>();
        return stub(ShipVariantAPI.class,(k,a)->switch(k) {
            case "clone" -> shuttleHull();
            case "getSource" -> source[0];
            case "setSource" -> source[0]=(VariantSource)a[0];
            case "addTag" -> tags.add((String)a[0]);
            case "hasTag" -> tags.contains(a[0]);
            default -> null;
        });
    }

    SwapTests() {
        ships.add(original);
        officers.add(originalData);
        player.getStats().setLevel(12);
        player.getStats().setSkillLevel("navigation",1);
    }

    void install(boolean toolkit) {
        var data=stub(FleetDataAPI.class,(k,a)->switch (k) {
            case "getMembersListCopy" -> new ArrayList<>(ships);
            case "getOfficersCopy" -> new ArrayList<>(officers);
            case "getMinCrew" -> ships.size()*15f;
            case "removeFleetMember" -> ships.remove(a[0]);
            case "removeOfficer" -> officers.removeIf(o->o.getPerson()==a[0]);
            case "getOfficerData" -> officers.stream().filter(o->o.getPerson()==a[0]).findFirst().orElse(null);
            case "addOfficer" -> officers.add(a[0] instanceof OfficerDataAPI d?d:officer((PersonAPI)a[0]));
            case "addFleetMember" -> {
                if (fail) {fail=false;throw new IllegalStateException("simulate failed installation");}
                ships.add((FleetMemberAPI)a[0]);
                yield null;
            }
            default -> null;
        });
        var cargo=stub(CargoAPI.class,(k,a)->switch(k) {
            case "getCrew" -> crew;
            case "addCrew" -> crew+=(int)a[0];
            case "removeCrew" -> crew-=(int)a[0];
            default -> null;
        });
        var flags=stub(MemoryAPI.class,(k,a)->switch(k) {
            case "set" -> memory.put((String)a[0],a[1]);
            case "contains" -> memory.containsKey(a[0]);
            case "getBoolean" -> Boolean.TRUE.equals(memory.get(a[0]));
            case "unset" -> memory.remove(a[0]);
            default -> null;
        });
        var fleet=stub(CampaignFleetAPI.class,(k,a)->switch(k) {
            case "getFaction" -> stub(FactionAPI.class,(s,x)->s.equals("getId")?"player":null);
            case "getLocation" -> new org.lwjgl.util.vector.Vector2f();
            case "getFleetData" -> data;
            case "getCargo" -> cargo;
            case "getMemoryWithoutUpdate" -> flags;
            case "getCommander" -> player;
            case "getFlagship" -> ships.stream().filter(FleetMemberAPI::isFlagship).findFirst().orElse(null);
            default -> null;
        });
        Global.setSector(stub(SectorAPI.class,(k,a)->switch(k) {
            case "getPlayerPerson" -> player;
            case "getPlayerFleet" -> fleet;
            case "getPlayerStats" -> player.getStats();
            case "getPersistentData" -> persist;
            default -> null;
        }));
        Global.setSettings(stub(SettingsAPI.class,(k,a)->switch(k) {
            case "getModManager" -> stub(ModManagerAPI.class,(s,x)->s.equals("isModEnabled") && toolkit);
            case "getLevelupPlugin" -> stub(LevelupPlugin.class,(s,x)->null);
            case "createFleetMember" -> {
                assert a[1].equals("shuttlepod_Hull");
                yield Tests.member(stockPod,null);
            }
            default -> null;
        }));
    }

    void compare(String id,CampaignFleetAPI template) {
        var sector=Global.getSector();
        var settings=Global.getSettings();
        try {
            install(true);
            PlayerFleetSwap.replace(id,id,List.of(template));
            assert PlayerFleetSwap.usedAdversarySetup()==template.hasTag(Adversary.APPLIED);
            assert skills(player.getStats()).equals(skills(template.getCommanderStats())):id;
            var expected=template.getFleetData().getMembersListCopy();
            assert ships.size()==expected.size():id;
            int humans=0;
            for (int i=0;i<ships.size();i++) {
                var old=expected.get(i);
                var m=ships.get(i);
                assert m!=old && m.getVariant()!=old.getVariant();
                var a=old.getCaptain();
                var b=m.getCaptain();
                if (a==null || a.isDefault()) {
                    assert b==null || b.isDefault();
                    continue;
                }
                assert a!=b && b!=null;
                assert skills(a.getStats()).equals(skills(b.getStats())):id;
                assert a.getStats().getLevel()==b.getStats().getLevel();
                assert Objects.equals(a.getAICoreId(),b.getAICoreId());
                if (a==template.getCommander()) assert b==player;
                else {
                    assert a.getPersonalityAPI().getId().equals(b.getPersonalityAPI().getId());
                    assert a.getMemoryWithoutUpdate().getBoolean(Adversary.EXCEPTIONAL)==b.getMemoryWithoutUpdate().getBoolean(Adversary.EXCEPTIONAL);
                    if (a.getAICoreId()==null) humans++;
                }
            }
            assert officers.size()==humans;
            assert crew==ships.size()*15;
            assert !memory.isEmpty();
            PlayerFleetSwap.restore();
            checkOriginal();
        } finally { Global.setSector(sector); Global.setSettings(settings); }
    }

    void checkOriginal() {
        assert ships.size()==1 && ships.get(0)==original && original.getCaptain()==player;
        assert officers.size()==1 && officers.get(0)==originalData && !originalData.isActivated();
        assert player.getStats().getLevel()==12 && skills(player.getStats()).equals(Map.of("navigation",1f));
        assert persist.isEmpty() && memory.isEmpty() && crew==15;
    }

    // RC10 looks stock modules up by ID until the parent gets a refitted copy.
    private static ShipVariantAPI modular(ShipVariantAPI child) {
        VariantSource[] source={VariantSource.STOCK};
        ShipVariantAPI[] module={child};
        return stub(ShipVariantAPI.class,(k,a)->switch(k) {
            case "clone" -> modular(module[0]);
            case "isStockVariant" -> source[0]==VariantSource.STOCK;
            case "setSource" -> source[0]=(VariantSource)a[0];
            case "getStationModules" -> child==null?Map.of():Map.of("slot","stock");
            case "getModuleSlots" -> child==null?List.of():List.of("slot");
            case "getModuleVariant" -> module[0];
            case "setModuleVariant" -> {
                var fit=(ShipVariantAPI)a[1];
                assert !fit.isStockVariant();
                module[0]=fit;
                yield null;
            }
            default -> null;
        });
    }

    static void run() {
        var wing=modular(null);
        var pod=modular(wing);
        var base=modular(pod);
        var ship=Tests.member(base,null);
        var fit=Fleets.copyShip(ship,0,true).getVariant();
        assert base.isStockVariant() && pod.isStockVariant() && wing.isStockVariant();
        assert !fit.isStockVariant() && !fit.getModuleVariant("slot").isStockVariant();
        assert !fit.getModuleVariant("slot").getModuleVariant("slot").isStockVariant();
        assert Fleets.copyShip(ship,1,false).getVariant().isStockVariant();
        var test=new SwapTests();
        var first=AdversaryTests.roster();
        first.addTag(Adversary.APPLIED);
        var escort=AdversaryTests.add(first,"escort",false);
        escort.getRepairTracker().setCR(100f);
        var second=AdversaryTests.roster();
        second.getCommander().setAICoreId("alpha_core");
        test.install(false);
        test.fail=true;
        try { PlayerFleetSwap.replace("first","first",List.of(first)); throw new AssertionError(); }
        catch(IllegalStateException expected){ assert expected.getMessage().contains("simulate"); }
        test.checkOriginal();
        PlayerFleetSwap.replace("first","first",List.of(first));
        assert test.ships.get(1).getRepairTracker().getBaseCR()==1f;
        assert escort.getRepairTracker().getBaseCR()==100f;
        var after=new ArrayList<>(test.ships);
        test.fail=true;
        try { PlayerFleetSwap.replace("second","second",List.of(second)); throw new AssertionError(); }
        catch(IllegalStateException expected){ assert expected.getMessage().contains("simulate"); }
        assert test.ships.equals(after);
        assert PlayerFleetSwap.currentId().equals("first") && PlayerFleetSwap.usedAdversarySetup();
        PlayerFleetSwap.replace("second","second",List.of(second,first));
        assert !PlayerFleetSwap.usedAdversarySetup();
        assert test.ships.size()==4 && PlayerFleetSwap.shuttle(test.ships.get(3));
        assert test.ships.get(3).getCaptain()==test.player;
        var shuttle=test.ships.get(3).getVariant();
        assert shuttle.getSource()==VariantSource.REFIT && shuttle.hasTag(Tags.NO_SIM) && shuttle.hasTag(Tags.NO_SELL);
        assert test.stockPod.getSource()==VariantSource.HULL && !test.stockPod.hasTag(Tags.NO_SIM);
        assert test.ships.get(0).getCaptain().getAICoreId().equals("alpha_core");
        assert PlayerFleetSwap.wasLead(test.ships.get(0));
        assert test.officers.size()==2;
        assert test.memory.isEmpty();
        test.install(false);
        var campaign=Global.getSector().getPlayerFleet();
        assert campaign.getFlagship()==test.ships.get(3);
        var simulation=Fleets.copy(campaign,0).getFleetData().getMembersListCopy();
        assert simulation.size()==3 && simulation.get(0).isFlagship();
        assert simulation.get(0).getCaptain().getAICoreId().equals("alpha_core");
        var export=new FleetExport(campaign,test.player);
        assert export.ships.size()==3 && export.flagship==null;
        assert PlayerFleetSwap.wasLead(export.ships.get(0).member());
        PlayerFleetSwap.restore();
        test.checkOriginal();
        System.out.println("Campaign swap passed: repeated replacement, core flagship, command shuttle, rollback and restore.");
    }
}
