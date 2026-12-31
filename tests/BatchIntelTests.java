package blackbox;

import blackbox.BatchIntel.*;
import blackbox.BatchReport.*;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.comm.IntelInfoPlugin;
import com.fs.starfarer.api.campaign.comm.IntelInfoPlugin.TableRowClickData;
import com.fs.starfarer.api.ui.*;
import java.util.*;
import static blackbox.Tests.*;

final class BatchIntelTests {
    static void run(BlackBox plugin,List<IntelInfoPlugin> entries,Batch stopped,Batch manual) throws Exception {
        assert entries.isEmpty();
        SessionIntel.finish(manual);
        assert entries.isEmpty() && !files.containsKey(BatchHistory.FILE);
        assert SessionIntel.finish(stopped).contains("compare");
        var partial=(BatchIntel)entries.get(0);
        var r=partial.report;
        assert r.setup.requested()==3 && r.played()==2 && r.wins==1 && r.partial();
        assert r.seconds==120 && r.winSeconds==60 && r.lossesInWins==0;
        assert r.totals[0].hull==160 && r.totals[1].destroyed==1;
        assert files.get(stopped.report.output.path()+"Data/batch.tsv").contains(r.totals[0].columns());
        var ship=r.ships.get(new Hull(0,"Vapor","vapor"));
        assert ship.fielded==2 && ship.survival()==50 && ship.total.deployed==60;
        assert ship.perMinute()==ship.damage() && r.weapons.get(new Weapon(new Hull(0,"Vapor","vapor"),"Test")).hull==160;
        var copy=new BatchHistory().recent().get(0);
        assert copy.setup.equals(r.setup) && copy.fights.equals(r.fights) && copy.folder.equals(stopped.report.output.path());
        var savedScreen=new Screen(700);
        savedScreen.open(new BatchIntel(copy),Tab.REPORT);
        assert savedScreen.text.toString().contains("saves/common/"+copy.folder):savedScreen.text;
        assert r.voice.equals(copy.voice) && copy.interrupted && copy.enemyDeploy.equals(r.enemyDeploy);
        assert Arrays.equals(copy.flagships,r.flagships) && copy.flagships[0].contains("Vapor");
        assert copy.totals[0].empByWeapon.equals(r.totals[0].empByWeapon);
        assert copy.ships.keySet().equals(r.ships.keySet());
        assert copy.totals[0].columns().equals(r.totals[0].columns());
        assert copy.totals[0].extraColumns().equals(r.totals[0].extraColumns());
        assert partial.getIntelTags(null).equals(Set.of("Black Box")) && partial.hasLargeDescription();
        assert !partial.hasSmallDescription() && !partial.isNew();
        assert SessionIntel.fight(r.fights.get(0))==null;
        var single=new Screen(700);
        single.open(partial,Tab.COMPARE);
        assert single.text.toString().contains("Run a second batch of at least two AI battles.") && single.links.isEmpty();
        var ui=Global.getSector().getIntel();
        var dialog=stub(InteractionDialogAPI.class,(s,x)->null);
        BatchIntel first=null;
        for (int i=0;i<5;i++) {
            var enemy=new FleetChoice("test","Ordo",List.of(fleet(true)),"");
            var next=new Batch(enemy,2,2,false,false,ObjectiveLayout.OFF,null,false);
            for (int j=0;j<2;j++) {
                next.launch(dialog);
                next.attached=true;
                checkReport(next,true,i==0?"test"+j:"test"+i+"-"+j);
            }
            assert SessionIntel.finish(next).contains("compare");
            var entry=(BatchIntel)entries.get(entries.size()-1);
            assert SessionIntel.batches().get(0)==entry.report;
            if (i==0) {
                first=entry;
                assert SessionIntel.fight(r.fights.get(0))==null;
                assert SessionIntel.fight(entry.report.fights.get(0))==entries.get(1);
                assert SessionIntel.fight(entry.report.fights.get(1))==entries.get(2);
                assert entry.getSortTier().ordinal()<entries.get(1).getSortTier().ordinal();
                for (int width:new int[]{620,1100}) {
                    var screen=new Screen(width);
                    screen.open(partial,Tab.REPORT);
                    assert screen.scrollers==1 && screen.images.size()==1;
                    assert screen.text.toString().contains(r.voice) && screen.text.toString().contains(r.flagships[0]);
                    assert screen.text.toString().contains("Ship damage and losses") && screen.text.toString().contains("EMP damage and penetration");
                    assert screen.text.toString().contains("Battle settings") && screen.links.isEmpty();
                    assert screen.text.toString().contains("Micromissile saturation");
                    assert screen.text.toString().contains("Fight results");
                    assert screen.text.toString().contains("Stopped at 2 of 3");
                    assert screen.text.toString().contains("[Fights with launchers, 1 / 2, -]"):screen.text;
                    assert screen.text.toString().contains("[Direct launches, 63,000.0, -]");
                    screen.open(entry,Tab.REPORT);
                    assert screen.text.toString().contains("mods/"+entry.report.folder);
                    assert screen.links.equals(entry.report.fights);
                    entry.tableRowClicked(screen.ui,new TableRowClickData(screen.links.get(0),null));
                    assert screen.selected==entries.get(1);
                    assert screen.text.toString().contains("Cost of each win");
                    assert screen.text.toString().contains("Weapons by damage to ships");
                    assert !screen.text.toString().contains("Weapons by damage to fighters");
                    assert screen.text.toString().contains("Batch summary") && screen.text.toString().contains("TSV exports");
                    assert !screen.text.toString().contains("launchers") && !screen.text.toString().contains("airborne");
                    screen.offset=712f;
                    screen.open(entry,screen.buttons.get("Totals"));
                    assert screen.offset==712f;
                    assert screen.text.toString().contains("Batch totals") && screen.text.toString().contains("TSV exports");
                    screen.open(entry,screen.buttons.get("Per fight"));
                    assert screen.offset==712f && screen.text.toString().contains("Average per fight");
                    screen.open(entry,Tab.SHIPS);
                    assert screen.offset==0;
                    assert screen.rows==1 && screen.text.toString().contains("Vapor");
                    screen.open(entry,Action.ENEMY);
                    assert screen.rows==2 && screen.text.toString().contains("Station");
                    screen.open(entry,PerformanceTable.Column.SURVIVE);
                    screen.open(entry,Tab.WEAPONS);
                    assert screen.rows==0 && screen.text.toString().contains("Ordo     /     Class, A to Z");
                    screen.open(entry,Action.PLAYER);
                    assert screen.rows==1 && screen.text.toString().contains("Test");
                    screen.open(entry,PerformanceTable.Column.HULL);
                    screen.open(entry,Action.ENEMY);
                    assert screen.rows==0;
                    screen.open(entry,Tab.FIGHTS);
                    assert screen.links.size()==2;
                    entry.tableRowClicked(screen.ui,new TableRowClickData(screen.links.get(0),null));
                    assert screen.selected==entries.get(2);
                    screen.open(entry,Tab.COMPARE);
                    assert screen.links.equals(List.of(r.setup.started()));
                    entry.tableRowClicked(screen.ui,new TableRowClickData(screen.links.get(0),null));
                    screen.open(entry,null);
                    assert screen.text.toString().contains("Battle settings differ");
                    assert screen.text.toString().contains("[Win rate, 0.0%, 50.0%]");
                    screen.open(entry,Tab.SHIPS);
                    assert screen.rows==2 && screen.text.toString().contains("Station");
                    screen.open(entry,Action.PLAYER);
                    screen.open(entry,Tab.REPORT);
                    screen.open(entry,Tab.COMPARE);
                    assert screen.text.toString().contains("[Win rate, 100.0%, 50.0%]");
                    assert screen.buttons.containsKey("Choose another batch");
                    screen.open(entry,Action.CHOOSE);
                    assert screen.links.size()==1;
                }
                entry.tableRowClicked(single.ui,new TableRowClickData(r.setup.started(),null));
                ui.setSelectedIntel(entry);
                for (boolean failed:new boolean[]{false,true}) {
                    plugin.beforeGameSave();
                    assert entries.isEmpty() && ui.getSelectedIntel()==null;
                    if (failed) plugin.onGameSaveFailed();
                    else plugin.afterGameSave();
                    assert entries.size()==4 && ui.getSelectedIntel()==entry;
                }
            }
            if (i<4) ui.setSelectedIntel(partial);
        }
        assert entries.size()==15 && !entries.contains(partial) && ui.getSelectedIntel()==null;
        assert SessionIntel.batches().size()==5 && new BatchHistory().recent().size()==5;
        single.open(first,Tab.COMPARE);
        assert single.links.size()==4 && !single.links.contains(r.setup.started());
        var latest=SessionIntel.batches().get(0);
        entries.clear();
        plugin.onGameLoad(false);
        assert entries.size()==5 && ((BatchIntel)entries.get(4)).report==latest;
        assert SessionIntel.fight(latest.fights.get(0))==null;
        var old=new Screen(700);
        old.open((BatchIntel)entries.get(4),Tab.FIGHTS);
        assert old.links.isEmpty() && old.rows==2;
        compareSettings(latest);
        var longRun=new BatchReport(new Setup(123,"Test","Test",500,400,2,"Off",false,false));
        for (int i=0;i<500;i++) longRun.add(r.fights.get(1));
        var paged=new BatchIntel(longRun);
        old.open(paged,Tab.FIGHTS);
        assert old.rows==20 && old.text.toString().contains("481 to 500 of 500");
        for (int i=1;i<=24;i++) old.open(paged,Action.NEXT);
        assert old.rows==20 && old.text.toString().contains("1 to 20 of 500");
        old.open(paged,Action.PREV);
        assert old.rows==20 && old.text.toString().contains("21 to 40 of 500");
        old.open(paged,Tab.REPORT);
        assert old.text.toString().contains("0 wins / 500 losses");
        assert old.text.toString().contains("481") && old.text.toString().contains("Open Fights for the full list.");
        assert old.links.isEmpty() && old.rows<60 && old.scrollers==1;
        reportLayout();
    }

    private static void compareSettings(BatchReport reference) {
        var s=reference.setup;
        var refit=new BatchReport(new Setup(123,"Refit",s.opponent(),s.requested(),s.size(),10,s.objectives(),s.deploy(),s.reroll()));
        reference.fights.forEach(refit::add);
        assert s.speed()==2 && !s.deploy() && reference.enemyDeploy.equals("Off");
        refit.enemyDeploy="Off";
        var entry=new BatchIntel(refit);
        var screen=new Screen(620);
        screen.open(entry,Tab.COMPARE);
        assert screen.links.contains(s.started());
        entry.tableRowClicked(screen.ui,new TableRowClickData(s.started(),null));
        screen.open(entry,null);
        String text=screen.text.toString();
        assert text.contains("10x") && text.contains("2x") && !text.contains("Battle settings differ");
        for (String enemy:List.of("On","Varies by fight")) {
            refit.enemyDeploy=enemy;
            screen.open(entry,null);
            text=screen.text.toString();
            assert text.contains("Battle settings differ (Enemy Deploy All).");
            assert text.contains("[Off, "+enemy+"]") && text.contains("[Off, Off]");
        }
    }

    private static void reportLayout() throws Exception {
        var r=new BatchReport(new Setup(123,"Your fleet","Enemy",2,400,2,"Off",false,false));
        r.voice=MenuGreetings.report("intel");
        r.flagships[0]="One (Vapor)";
        r.flagships[1]="Two (Haze)";
        r.enemyDeploy="On";
        r.wallSeconds=90;
        r.add(new Fight(true,80,new Side(1,0,0,50,-1,100),new Side(1,0,0,100,-1,100)));
        r.add(new Fight(true,100,new Side(0,0,0,0,-1,0),new Side(1,0,0,100,-1,100)));
        var fleet=r.totals[0];
        fleet.fieldedDP=100;
        fleet.lostDP=50;
        fleet.interceptions=42;
        fleet.emp=100;
        fleet.empByWeapon.put("Test",new FleetStats.Disables(3,4));
        for (String hull:List.of("Vapor","Haze")) {
            var c=new ClassStats();
            c.fielded=2;
            c.total.hull=300;
            r.ships.put(new Hull(0,hull,hull),c);
            var shot=new Reports.Stats();
            shot.emp=50;
            shot.fighterShields=11;
            shot.interceptions=21;
            r.weapons.put(new Weapon(new Hull(0,hull,hull),"Test"),shot);
        }
        var original=Global.getSettings();
        Global.setSettings(stub(com.fs.starfarer.api.SettingsAPI.class,(k,a)->switch(k) {
            case "getSpriteName" -> "box.png";
            case "getHullSpec" -> {
                if (a[0].equals("Haze")) throw new RuntimeException("Mod disabled");
                yield stub(com.fs.starfarer.api.combat.ShipHullSpecAPI.class,(m,v)->m.equals("getSpriteName")?"vapor.png":null);
            }
            case "getSprite" -> stub(com.fs.starfarer.api.graphics.SpriteAPI.class,(m,v)->m.equals("getWidth")?120f:40f);
            default -> null;
        }));
        try {
            var screen=new Screen(620);
            screen.open(new BatchIntel(r),null);
            String text=screen.text.toString();
            assert screen.scrollers==1 && screen.images.equals(List.of("box.png","vapor.png"));
            assert text.contains("Haze") && text.contains("The quickest win cost the most.");
            assert text.contains("Weapons by damage to fighters") && text.contains("Weapons by missile kills");
            assert text.contains("[Test, 100, 100.0%, 3, 4]") && text.contains("2.0x") : text;
            assert screen.bars.size()==1 && Math.abs(screen.bars.get(0)-(605*.17-10)/2)<.01;
            assert !text.contains("Micromissile saturation");
            var splitOnly=new BatchReport(r.setup);
            var fight=new FleetStats[]{new FleetStats(),new FleetStats()};
            Reports.includeRows(fight,"t","t\tEnemy\tShip\tH\ts\tShip\tThrush splits\t5\t5\t0.5\t4\t30\t60\t\t\t0\n"
                    +"t\tEnemy\tSaturation\tAll\t\t\tDirect + Thrush\t5\t5\t0.5\t4\t30\t60\t\t\t0\n");
            splitOnly.totals[1].addFight(fight[1]);
            splitOnly.add(Fight.of(false,60,fight));
            screen.open(new BatchIntel(splitOnly),Tab.REPORT);
            String splits=screen.text.toString();
            assert splits.contains("[Thrush splits, -, 5.0]") && !splits.contains("Direct launches"):splits;
            assert splits.contains("[Average airborne, -, 0.5]") && splits.contains("[Peak airborne (median / max), -, 4.0 / 4]");
            for (int i=1;i<=30;i++) {
                var c=new ClassStats();
                c.fielded=1;
                c.total.hull=i;
                r.ships.put(new Hull(1,"Class "+i,"ship"+i),c);
                r.weapons.put(new Weapon(new Hull(1,"Class "+i,"ship"+i),"Gun "+i),c.total);
            }
            screen.open(new BatchIntel(r),null);
            assert screen.images.size()==12; // Logo, Vapor and ten opposing classes.
            assert screen.text.toString().contains("Class 21") && !screen.text.toString().contains("Class 20");
            assert screen.text.toString().contains("Gun 26") && !screen.text.toString().contains("Gun 25");
            assert r.ships.size()==32 && r.weapons.size()==32;
            var entry=new BatchIntel(r);
            screen.open(entry,Tab.SHIPS);
            screen.open(entry,Action.ENEMY);
            screen.open(entry,Action.NEXT);
            assert screen.rows==10;
            screen.open(entry,Tab.WEAPONS);
            assert screen.rows==20 && screen.text.toString().contains("1 to 20 of 30");
        } finally {
            Global.setSettings(original);
        }
    }

    static final class Screen {
        final List<Object> links=new ArrayList<>();
        final StringBuilder text=new StringBuilder();
        final int width;
        final List<String> images=new ArrayList<>();
        final List<Float> bars=new ArrayList<>();
        final Map<String,Object> buttons=new HashMap<>();
        float offset;
        int columns,rows,scrollers;
        IntelInfoPlugin selected;
        final IntelUIAPI ui=stub(IntelUIAPI.class,(k,a)->{
            if (k.equals("selectItem")) selected=(IntelInfoPlugin)a[0];
            return null;
        });
        Screen(int width) { this.width=width; }
        void open(BatchIntel entry,Object action) {
            entry.buttonPressConfirmed(action,ui);
            links.clear();
            buttons.clear();
            offset=0;
            text.setLength(0);
            rows=scrollers=0;
            images.clear();
            bars.clear();
            var panel=stub(CustomPanelAPI.class,(k,a)->switch(k) {
                case "createUIElement" -> {
                    if ((boolean)a[2]) scrollers++;
                    float w=(float)a[0],h=(float)a[1];
                    assert w>0 && w<=width && h>0 && h<=440;
                    yield stub(TooltipMakerAPI.class,this::element);
                }
                case "addUIElement" -> stub(PositionAPI.class,(s,x)->null);
                default -> null;
            });
            entry.createIntelInfo(stub(TooltipMakerAPI.class,this::element),IntelInfoPlugin.ListInfoMode.INTEL);
            entry.createLargeDescription(panel,width,440);
            assert !text.toString().contains("NaN") && !text.toString().contains("Infinity");
        }
        private Object element(String method,Object[] a) {
            switch (method) {
                case "beginTable","beginTable2" -> {
                    Object[] headers=(Object[])a[a.length-1];
                    columns=headers.length/2;
                    float total=0;
                    for (int i=0;i<headers.length;i+=2) {
                        text.append(headers[i]);
                        total+=(float)headers[i+1];
                    }
                    assert total<=width;
                }
                case "addRow","addRowWithGlow" -> {
                    var cells=(Object[])a[0];
                    assert Arrays.stream(cells).filter(c->c instanceof String || c instanceof LabelAPI).count()==columns;
                    rows++;
                    text.append(Arrays.toString(cells));
                }
                case "addPara","addSectionHeading" -> {
                    text.append(a[0]).append(Arrays.deepToString(a));
                    return stub(LabelAPI.class,(s,x)->null);
                }
                case "beginImageWithText" -> {
                    assert (float)a[1]>0 && (float)a[2]<=width;
                    images.add((String)a[0]);
                    return stub(TooltipMakerAPI.class,this::element);
                }
                case "createLabel" -> {
                    return stub(LabelAPI.class,(s,x)->s.equals("getPosition")?stub(PositionAPI.class,(k,v)->{
                        if (k.equals("setSize")) bars.add((float)v[0]);
                        return null;
                    }):null);
                }
                case "shortenString" -> { return a[0]; }
                case "computeStringWidth" -> { return ((String)a[0]).length()*8f; }
                case "getExternalScroller" -> {
                    return stub(ScrollPanelAPI.class,(s,x)->{
                        if (s.equals("getYOffset")) return offset;
                        if (s.equals("setYOffset")) offset=(float)x[0];
                        return null;
                    });
                }
                case "addButton" -> {
                    buttons.put((String)a[0],a[1]);
                    return stub(ButtonAPI.class,(s,x)->null);
                }
                case "setIdForAddedRow" -> links.add(a[0]);
                case "addTooltipToAddedRow" -> ((TooltipMakerAPI.TooltipCreator)a[0])
                        .createTooltip(stub(TooltipMakerAPI.class,this::element),false,null);
            }
            return null;
        }
    }
}
