package blackbox;

import blackbox.BatchReport.*;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.impl.campaign.intel.BaseIntelPlugin;
import com.fs.starfarer.api.ui.*;
import com.fs.starfarer.api.util.Misc;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

final class BatchIntel extends BaseIntelPlugin {
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("dd MMM  HH:mm:ss",Locale.ENGLISH);
    static final int PAGE=20;
    enum Tab {
        REPORT("Report"), SHIPS("Ships"), WEAPONS("Weapons"), FIGHTS("Fights"), COMPARE("Compare");
        final String label;
        Tab(String label) { this.label=label; }
    }
    enum Action { PLAYER, ENEMY, PREV, NEXT, CHOOSE }
    private record FleetFigures(boolean totals,ScrollPanelAPI scroll) {}

    final BatchReport report;
    private final PerformanceTable table=new PerformanceTable();
    private Tab tab=Tab.REPORT;
    private int side,page;
    private boolean totals;
    private float reportY;
    private long comparison=-1;

    BatchIntel(BatchReport report) {
        this.report=report;
        setNew(false);
    }

    @Override public String getIcon() { return Global.getSettings().getSpriteName("aero_black_box","icon"); }
    @Override protected String getName() { return "Batch / "+date(report); }
    @Override public Set<String> getIntelTags(SectorMapAPI map) { return new LinkedHashSet<>(List.of(BlackBox.FOLDER)); }
    @Override public IntelSortTier getSortTier() { return IntelSortTier.TIER_1; }
    @Override public String getSortString() { return "Batch "+(Long.MAX_VALUE-report.setup.started()); }
    @Override public boolean hasSmallDescription() { return false; }
    @Override public boolean hasLargeDescription() { return true; }
    @Override public boolean hasImportantButton() { return false; }
    @Override public boolean isHidden() { return hidden!=null; }

    static String date(BatchReport r) {
        return DATE.format(Instant.ofEpochMilli(r.setup.started()).atZone(ZoneId.systemDefault()));
    }
    static String number(double value) {
        return Double.isFinite(value)?String.format(Locale.US,"%,.0f",value):"-";
    }
    static String decimal(double value) {
        return Double.isFinite(value)?String.format(Locale.US,"%,.1f",value):"-";
    }
    static String score(BatchReport r) {
        int losses=r.played()-r.wins;
        return r.wins+(r.wins==1?" win":" wins")+" / "+losses+(losses==1?" loss":" losses");
    }
    static String progress(BatchReport r) {
        return r.partial()?"Stopped at "+r.played()+" of "+r.setup.requested():r.played()+" fights";
    }

    @Override public void createIntelInfo(TooltipMakerAPI info,ListInfoMode mode) {
        info.addPara("Batch     "+decimal(report.winRate())+"% wins     "+progress(report),getTitleColor(mode),0f);
        info.addPara(report.setup.player()+" vs "+report.setup.opponent(),2f);
        info.addPara(date(report),Misc.getGrayColor(),2f);
    }

    @Override public void buttonPressConfirmed(Object id,IntelUIAPI ui) {
        if (id instanceof Tab next) {
            if (next!=tab) {
                tab=next;
                page=0;
                table.reset(tab==Tab.WEAPONS);
            }
        } else if (id instanceof FleetFigures figures) {
            if (totals==figures.totals()) return;
            totals=figures.totals();
            reportY=figures.scroll().getYOffset();
        } else if (id instanceof Action action) {
            switch (action) {
                case PLAYER,ENEMY -> { side=action==Action.PLAYER?0:1; page=0; }
                case PREV -> page=Math.max(0,page-1);
                case NEXT -> page++;
                case CHOOSE -> comparison=-1;
            }
        } else if (id instanceof PerformanceTable.Column column) {
            table.sortBy(column);
            page=0;
        } else return;
        ui.updateUIForItem(this);
    }

    @Override public void tableRowClicked(IntelUIAPI ui,TableRowClickData row) {
        if (tab==Tab.COMPARE && row.rowId instanceof Long stamp) {
            comparison=stamp;
            ui.updateUIForItem(this);
        } else if ((tab==Tab.FIGHTS || tab==Tab.REPORT) && row.rowId instanceof Fight run) {
            var fight=SessionIntel.fight(run);
            if (fight!=null) ui.selectItem(fight);
        }
    }

    // Keep navigation outside the scrolling table, including on smaller screens.
    static ButtonAPI button(CustomPanelAPI panel,String label,Object id,float x,float y,float width,boolean selected) {
        var element=panel.createUIElement(width,24f,false);
        if (width<74f) element.setButtonFontVictor10();
        else if (width<114f) element.setButtonFontVictor14();
        var faction=Global.getSector().getPlayerFaction();
        var b=element.addButton(label,id,faction.getBaseUIColor(),faction.getDarkUIColor(),width,24f,0f);
        if (selected) b.highlight();
        panel.addUIElement(element).inTL(x,y);
        return b;
    }
    private void sides(CustomPanelAPI panel,float width) {
        button(panel,"Your side",Action.PLAYER,0,31,width/2-2,side==0);
        button(panel,"Opponent",Action.ENEMY,width/2+2,31,width/2-2,side==1);
    }
    private void pages(CustomPanelAPI panel,float width,int count) {
        int pages=Math.max(1,(count+PAGE-1)/PAGE);
        page=Math.min(page,pages-1);
        float w=width/5;
        button(panel,"Previous",Action.PREV,width-2*w,31,w-2,false).setEnabled(page>0);
        button(panel,"Next",Action.NEXT,width-w+2,31,w-2,false).setEnabled(page+1<pages);
    }
    private String range(int count) {
        if (count<=PAGE) return "";
        return (page*PAGE+1)+" to "+Math.min(count,(page+1)*PAGE)+" of "+count+"     /     ";
    }

    @Override public void createLargeDescription(CustomPanelAPI panel,float width,float height) {
        // The native elements reserve 5 px on each side and 5 px for the scrollbar.
        float w=width-15f;
        float step=w/Tab.values().length;
        for (var item:Tab.values())
            button(panel,item.label,item,step*item.ordinal(),0,step-3,tab==item);
        switch(tab) {
            case REPORT -> {
                var info=panel.createUIElement(width,height-63,true);
                new IntelReport(info,w,report,totals).show(getIcon());
                panel.addUIElement(info).inTL(0,63);
                // Changing units rebuilds the panel. Keep the table under the reader's eyes.
                var scroll=info.getExternalScroller();
                if (reportY!=0) {
                    scroll.setYOffset(reportY);
                    scroll.clampOffset();
                    reportY=0;
                }
                button(panel,"Per fight",new FleetFigures(false,scroll),0,31,step-3,!totals);
                button(panel,"Totals",new FleetFigures(true,scroll),step,31,step-3,totals);
                var note=panel.createUIElement(w-2*step,24f,false);
                note.addPara("Applies to fleet tables.",0f);
                panel.addUIElement(note).inTL(2*step+4,35);
            }
            case SHIPS,WEAPONS -> {
                sides(panel,w*.57f);
                var rows=table.rows(report,side,tab==Tab.WEAPONS);
                pages(panel,w,rows.size());
                String name=side==0?report.setup.player():report.setup.opponent();
                table.show(panel,w,height,rows,page,range(rows.size())+name,tab==Tab.WEAPONS);
            }
            case FIGHTS -> {
                pages(panel,w,report.played());
                var info=panel.createUIElement(width,height-63,true);
                fights(info,w);
                panel.addUIElement(info).inTL(0,63);
            }
            case COMPARE -> {
                var other=SessionIntel.batches().stream().filter(r->r!=report && r.setup.started()==comparison)
                        .findFirst().orElse(null);
                if (other==null) comparison=-1;
                else {
                    sides(panel,w*.57f);
                    button(panel,"Choose another batch",Action.CHOOSE,w*.6f,31,w*.4f-3,false);
                }
                float y=other==null?34:63;
                var info=panel.createUIElement(width,height-y,true);
                if (other==null) choose(info,w);
                else compare(info,w,other);
                panel.addUIElement(info).inTL(0,y);
            }
        }
    }

    static void deployment(TooltipMakerAPI info,BatchReport r) {
        info.addPara("Deploy All     /     Your side %s     /     Opponent %s",4f,Misc.getHighlightColor(),
                r.setup.deploy()?"On":"Off",Objects.toString(r.enemyDeploy,"Unknown"));
    }

    private static void matchup(TooltipMakerAPI info,BatchReport r,String title) {
        var s=r.setup;
        info.addSectionHeading(title+"     /     "+date(r)+"     /     "+progress(r),Alignment.MID,3);
        info.addPara("%s vs %s",6f,Misc.getHighlightColor(),s.player(),s.opponent());
        info.addPara("Battle size "+s.size()+"    /    Objectives "+s.objectives()+"    /    "+
                (s.reroll()?"New opponent each fight":"Fixed opponent")+"    /    "+s.speed()+"x",3f);
        deployment(info,r);
    }

    private void choose(TooltipMakerAPI info,float w) {
        matchup(info,report,"Selected batch");
        if (SessionIntel.batches().size()<2) {
            info.addPara("Run a second batch of at least two AI battles.",12f);
            return;
        }
        info.addPara("Select another batch to compare results per fight.",12f);
        info.beginTable(getFactionForUIColors(),26f,"Started",w*.23f,"Your side",w*.28f,"Opponent",w*.28f,
                "Fights",w*.10f,"Won",w*.11f);
        info.makeTableItemsClickable();
        for (var r:SessionIntel.batches()) {
            if (r==report) continue;
            info.addRow(date(r),info.shortenString(r.setup.player(),w*.28f-10),info.shortenString(r.setup.opponent(),w*.28f-10),
                    ""+r.played(),decimal(r.winRate())+"%");
            info.setIdForAddedRow(r.setup.started());
        }
        info.addTable("",0,8f);
    }

    private void compare(TooltipMakerAPI info,float w,BatchReport other) {
        matchup(info,report,"This batch");
        info.addSpacer(6);
        matchup(info,other,"Other batch");
        var a=report.setup;
        var b=other.setup;
        var differences=new StringJoiner(", ");
        if (a.size()!=b.size()) differences.add("battle size");
        if (!a.objectives().equals(b.objectives())) differences.add("objectives");
        if (a.deploy()!=b.deploy()) differences.add("Player Deploy All");
        if (!Objects.equals(report.enemyDeploy,other.enemyDeploy)) differences.add("Enemy Deploy All");
        if (a.reroll()!=b.reroll()) differences.add("enemy rerolls");
        if (differences.length()>0)
            info.addPara("Battle settings differ ("+differences+").",Misc.getHighlightColor(),8);
        else if (a.reroll() || a.objectives().equals(ObjectiveLayout.RANDOM.label))
            info.addPara("Random opponents or objective layouts can affect the comparison.",8);
        info.beginTable(getFactionForUIColors(),22f,side==0?"Your side":"Opponent",w*.46f,"This batch",w*.27f,"Other batch",w*.27f);
        double p=side==0?report.winRate():100-report.winRate();
        double q=side==0?other.winRate():100-other.winRate();
        info.addRowWithGlow("Win rate",decimal(p)+"%",decimal(q)+"%");
        info.addRow("Average fight",BatchSummary.time(report.seconds/report.played()),BatchSummary.time(other.seconds/other.played()));
        for (var section:Section.values()) stats(info,section,report,side,other,side,false);
        info.addTable("",0,10f);
        info.addPara("Counts and damage are per completed fight. Rates use the full time measured.",8);
        launcherNote(info,report.totals[side],other.totals[side]);
    }

    static String percent(double value) {
        return Double.isFinite(value)?decimal(value)+"%":"-";
    }

    private static String peaks(BatchReport report,int side) {
        var s=report.totals[side].missiles;
        if (s.coveredFights==0) return "-";
        return decimal(BatchSummary.medianPeak(report.fights,side))+" / "+number(s.peak);
    }

    private static String coverage(int fights,int played) {
        return fights>0?fights+" / "+played:"-";
    }

    static void launcherNote(TooltipMakerAPI info,FleetStats x,FleetStats y) {
        if (x.missiles.coveredFights+y.missiles.coveredFights>0)
            info.addPara("Launch rates use fights with direct launchers. Airborne counts include Thrush splits too.",4f);
    }

    private static String launches(int count,int fights,boolean totals) {
        if (fights==0) return "-";
        return totals?number(count):decimal((double)count/fights);
    }

    enum Section {
        FLEETS("Fleet comparison"), DAMAGE("Ship damage and losses"), EMP("EMP damage and penetration"),
        MICROS("Micromissile saturation");

        final String title;
        Section(String title) { this.title=title; }
    }

    // Report compares two fleets. Compare puts the same fleet columns from two batches side by side.
    static void stats(TooltipMakerAPI info,Section section,BatchReport a,int left,BatchReport b,int right,boolean totals) {
        FleetStats x=a.totals[left],y=b.totals[right];
        double n=totals?1:a.played(),m=totals?1:b.played();
        switch (section) {
            case FLEETS -> {
                info.addRow("DP fielded",decimal(x.fieldedDP/n),decimal(y.fieldedDP/m));
                info.addRow("DP lost",decimal(x.lostDP/n),decimal(y.lostDP/m));
                info.addRow("Share of fielded DP lost",percent(x.dpLossPercent()),percent(y.dpLossPercent()));
                info.addRow("DP lost per victory",decimal(BatchSummary.dpLostPerWin(a.fights,left)),
                        decimal(BatchSummary.dpLostPerWin(b.fights,right)));
                info.addRow("Ships lost",decimal((x.disabled+x.destroyed)/n),decimal((y.disabled+y.destroyed)/m));
                info.addRow("Damage to ships",number(x.shipDamage()/n),number(y.shipDamage()/m));
                info.addRow("Damage to fighters",number(x.fighterDamage()/n),number(y.fighterDamage()/m));
                info.addRow("Fighter kills",decimal(x.fighterKills/n),decimal(y.fighterKills/m));
                info.addRow("Missiles intercepted",decimal(x.interceptions/n),decimal(y.interceptions/m));
                info.addRow("Damage / DP-minute",decimal(x.damagePerDPMinute()),decimal(y.damagePerDPMinute()));
            }
            case DAMAGE -> {
                info.addRow("Shield damage",number(x.shield/n),number(y.shield/m));
                info.addRow("Armor damage",number(x.armor/n),number(y.armor/m));
                info.addRow("Hull damage",number(x.hull/n),number(y.hull/m));
                info.addRow("Hull damage / deployed min",number(x.hull*60/x.deployed),number(y.hull*60/y.deployed));
                info.addRow("Ship kills",decimal(x.kills/n),decimal(y.kills/m));
                info.addRow("Ships disabled",decimal(x.disabled/n),decimal(y.disabled/m));
                info.addRow("Ships destroyed",decimal(x.destroyed/n),decimal(y.destroyed/m));
                info.addRow("Ships retreated",decimal(x.retreated/n),decimal(y.retreated/m));
            }
            case EMP -> {
                info.addRow("EMP damage",number(x.emp/n),number(y.emp/m));
                if (x.pierce+y.pierce>0) info.addRow("EMP through shields",number(x.pierce/n),number(y.pierce/m));
                if (x.trackedEMP+y.trackedEMP>0) {
                    info.addRow("Confirmed through shields",percent(x.throughPercent()),percent(y.throughPercent()));
                    info.addRow("Unknown EMP contact",percent(x.unknownPercent()),percent(y.unknownPercent()));
                }
                if (x.weapons+y.weapons>0) info.addRow("EMP-only weapon disables",decimal(x.weapons/n),decimal(y.weapons/m));
                if (x.engines+y.engines>0) info.addRow("EMP-only engine disables",decimal(x.engines/n),decimal(y.engines/m));
                if (x.piercingHits+y.piercingHits>0) info.addRow("Through-shield EMP hits",decimal(x.piercingHits/n),decimal(y.piercingHits/m));
                if (x.mixedWeapons+y.mixedWeapons>0) info.addRow("Mixed-hit weapon disables",decimal(x.mixedWeapons/n),decimal(y.mixedWeapons/m));
                if (x.mixedEngines+y.mixedEngines>0) info.addRow("Mixed-hit engine disables",decimal(x.mixedEngines/n),decimal(y.mixedEngines/m));
            }
            case MICROS -> {
                var p=x.missiles;
                var q=y.missiles;
                if (p.coveredFights+q.coveredFights==0) return;
                if (p.directFights+q.directFights>0) {
                    info.addRow("Fights with launchers",coverage(p.directFights,a.played()),coverage(q.directFights,b.played()));
                    info.addRow("Direct launches",launches(p.direct,p.directFights,totals),launches(q.direct,q.directFights,totals));
                    info.addRow("Direct / battle min",decimal(p.launchesPerMinute()),decimal(q.launchesPerMinute()));
                }
                if (p.thrushFights+q.thrushFights>0) {
                    info.addRow("Fights with Thrush",coverage(p.thrushFights,a.played()),coverage(q.thrushFights,b.played()));
                    info.addRow("Thrush splits",launches(p.splits,p.thrushFights,totals),launches(q.splits,q.thrushFights,totals));
                    if (p.directFights+q.directFights>0)
                        info.addRow("Fights for saturation",coverage(p.coveredFights,a.played()),coverage(q.coveredFights,b.played()));
                }
                info.addRow("Average airborne",decimal(p.meanAirborne()),decimal(q.meanAirborne()));
                info.addRow("Peak airborne (median / max)",peaks(a,left),peaks(b,right));
            }
        }
    }

    private void fights(TooltipMakerAPI info,float w) {
        // Put the runs with live DCR links on the first page, even after 500 fights.
        int end=report.played()-page*PAGE;
        int start=Math.max(0,end-PAGE);
        String range=report.played()>PAGE?"Runs "+(start+1)+" to "+end+" of "+report.played()+"     /     ":"";
        info.addPara(range+report.setup.player()+" vs "+report.setup.opponent(),0f);
        boolean linked=report.fights.subList(start,end).stream().anyMatch(f->SessionIntel.fight(f)!=null);
        info.addPara("Losses include disabled and destroyed ships."+
                (linked?" Select a row marked DCR to open the full report.":""),5f);
        info.beginTable(getFactionForUIColors(),23f,"Run",w*.11f,"Result",w*.17f,"Time",w*.14f,
                "Your losses",w*.23f,"Enemy losses",w*.23f,"Report",w*.12f);
        if (linked) info.makeTableItemsClickable();
        for (int i=end-1;i>=start;i--) {
            var fight=report.fights.get(i);
            boolean live=linked && SessionIntel.fight(fight)!=null;
            info.addRow(""+(i+1),fight.won()?Misc.getPositiveHighlightColor():Misc.getNegativeHighlightColor(),
                    fight.won()?"Victory":"Defeat",BatchSummary.time(fight.seconds()),""+fight.player().lost(),
                    ""+fight.enemy().lost(),live?"DCR":"");
            if (live) info.setIdForAddedRow(fight);
        }
        info.addTable("",0,8f);
        info.addPara("The last 20 individual DCR reports stay available until you load a save. Every fight is also on disk.",8f);
    }
}
