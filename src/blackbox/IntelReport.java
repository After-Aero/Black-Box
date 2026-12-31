package blackbox;

import blackbox.BatchReport.*;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import java.awt.Color;

import static blackbox.BatchIntel.*;
import static blackbox.BatchSummary.time;
import static blackbox.PerformanceTable.compact;

// Keep the full lists on their own tabs. This page only needs the leaders and the last 20 fights.
final class IntelReport {
    private static final int CLASS_LIMIT=10;
    private final TooltipMakerAPI info;
    private final float w;
    private final BatchReport batch;
    private final boolean totals;
    private final FactionAPI faction=Global.getSector().getPlayerFaction();
    private final Color gold=Misc.getHighlightColor();

    IntelReport(TooltipMakerAPI info,float width,BatchReport batch,boolean totals) {
        this.info=info;
        w=width;
        this.batch=batch;
        this.totals=totals;
    }

    void show(String icon) {
        header(icon);
        fights();
        classes(0);
        classes(1);
        fleetTable(Section.FLEETS);
        info.addPara("A 10 DP frigate deployed for two minutes counts as 20 DP-minutes.",5f);
        weapons("Weapons by damage to ships",Ranking.SHIPS);
        weapons("Weapons by damage to fighters",Ranking.FIGHTERS);
        weapons("Weapons by missile kills",Ranking.MISSILES);
        fleetTable(Section.DAMAGE);
        info.addPara("Hull damage per minute uses the combined time each fleet's ships spent deployed.",5f);
        var a=batch.totals[0];
        var b=batch.totals[1];
        if (a.emp+b.emp+a.trackedEMP+b.trackedEMP>0) {
            fleetTable(Section.EMP);
            info.addPara("Penetration uses tracked EMP damage. Mixed hits also damaged shields, armor or hull.",5f);
            empWeapons();
        }
        if (a.missiles.coveredFights+b.missiles.coveredFights>0) {
            fleetTable(Section.MICROS);
            launcherNote(info,a,b);
        }
        settings();
    }

    private void heading(String title) {
        info.addSectionHeading(title,Alignment.LMID,14f);
    }

    private void header(String icon) {
        var setup=batch.setup;
        info.addSectionHeading("BLACK BOX     /     "+date(batch)+"     /     "+progress(batch),Alignment.LMID,3f);
        var title=info.beginImageWithText(icon,56f,w,true);
        if (batch.voice!=null) title.addPara(batch.voice,Color.LIGHT_GRAY,0f).italicize();
        title.addPara("%s vs %s",4f,gold,setup.player(),setup.opponent());
        title.addPara("Flagships     "+batch.flagships[0]+"     /     "+batch.flagships[1],3f);
        info.addImageWithText(8f);
        if (batch.partial()) info.addPara(batch.interrupted?"The unfinished fight doesn't count.":"Only completed fights count.",gold,6f);
        info.addPara("%s     /     %s win rate     /     %s average fight     /     %s median",10f,gold,
                score(batch),percent(batch.winRate()),time(batch.seconds/batch.played()),time(BatchSummary.medianTime(batch.fights)));
        if (batch.wins>0) {
            info.addPara("Average win     %s     /     %s DP lost     /     %s ships lost",4f,gold,
                    time(batch.winSeconds/batch.wins),decimal(BatchSummary.dpLostPerWin(batch.fights,0)),
                    decimal((double)batch.lossesInWins/batch.wins));
        }
        int losses=batch.played()-batch.wins;
        if (losses>0) info.addPara("Average defeat     %s",4f,gold,time((batch.seconds-batch.winSeconds)/losses));
        if (batch.exportIssue!=null) info.addPara("%s",8f,gold,batch.exportIssue);
        else info.addPara("Batch summary. Full details in the TSV exports.",Misc.getGrayColor(),6f);
    }

    private void fights() {
        int n=batch.played(),start=Math.max(0,n-PAGE);
        heading(batch.wins==n && n>1?"Cost of each win":"Fight results");
        String note=BatchSummary.costNote(batch.fights);
        if (!note.isEmpty()) info.addPara(note,6f);
        if (start>0) info.addPara("Showing fights %s to %s. Open Fights for the full list.",6f,gold,""+(start+1),""+n);
        boolean linked=batch.fights.subList(start,n).stream().anyMatch(f->SessionIntel.fight(f)!=null);
        String link=linked?" Click a DCR row for the full report.":"";
        var fleet=batch.totals[0];
        if (fleet.fieldedDP>0)
            info.addPara("You lost %s of the DP you deployed. Bars show the share lost per fight."+link,6f,gold,percent(fleet.dpLossPercent()));
        else info.addPara("No DP deployed on your side."+link,6f);
        float barWidth=w*.17f;
        info.beginTable(faction,22f,"Fight",w*.12f,"Result",w*.10f,"Time",w*.10f,"Ships lost",w*.135f,
                "Your DP lost",w*.195f,"Share lost",barWidth,"Enemy DP lost",w*.18f);
        if (linked) info.makeTableItemsClickable();
        for (int i=start;i<n;i++) {
            var f=batch.fights.get(i);
            boolean live=linked && SessionIntel.fight(f)!=null;
            var own=f.player();
            double share=own.lossPercent();
            var color=f.won()?Misc.getPositiveHighlightColor():Misc.getNegativeHighlightColor();
            String lost=own.fieldedDP()>0?own.dpLost()+" ("+percent(share)+")":"-";
            var bar=info.createLabel(" ",gold);
            if (share>0) {
                bar.setBackgroundColor(gold);
                bar.getPosition().setSize((float)((barWidth-10)*Math.min(1,share/100)),7f);
            }
            info.addRow((i+1)+(live?" DCR":""),color,f.won()?"Win":"Loss",time(f.seconds()),""+own.lost(),
                    lost,Alignment.LMID,gold,bar,""+f.enemy().dpLost());
            if (live) info.setIdForAddedRow(f);
        }
        info.addTable("",0,6f);
        info.addPara("Losses include disabled and destroyed ships. Retreats count as surviving.",5f);
    }

    private void classes(int side) {
        var classes=batch.classes(side);
        if (classes.isEmpty()) return;
        heading(sideName(side));
        if (side==0) {
            String note=BatchSummary.classNote(batch);
            if (!note.isEmpty()) info.addPara(note,6f);
        }
        if (classes.size()>CLASS_LIMIT)
            info.addPara("Top "+CLASS_LIMIT+" classes by ship damage. See all "+classes.size()+" under Ships.",6f);
        for (var entry:classes.subList(0,Math.min(CLASS_LIMIT,classes.size()))) {
            var c=entry.getValue();
            var line=shipLine(entry.getKey().id());
            line.addPara("%s     /     %s fielded     /     %s lost     /     %s average time",line==info?9f:0f,gold,
                    batch.label(entry.getKey()),number(c.fielded),number(c.total.disabled+c.total.destroyed),time(c.total.deployed/c.fielded));
            line.addPara("Per ship     %s to ships     /     %s to fighters     /     %s ship dmg/min",3f,gold,
                    number(c.perShip()),number(c.total.fighterDamage()/c.fielded),number(c.perMinute()));
            if (line!=info) info.addImageWithText(8f);
        }
    }

    private TooltipMakerAPI shipLine(String hullId) {
        // History outlives the mod list. A missing hull still gets its figures.
        if (hullId==null || hullId.isBlank()) return info;
        var settings=Global.getSettings();
        try {
            var spec=settings.getHullSpec(hullId);
            if (spec==null || spec.getSpriteName()==null) return info;
            var image=settings.getSprite(spec.getSpriteName());
            if (image==null || image.getWidth()<=0 || image.getHeight()<=0) return info;
            float height=Math.min(40f,60f*image.getHeight()/image.getWidth());
            return info.beginImageWithText(spec.getSpriteName(),height,w,true);
        } catch (RuntimeException missing) {
            return info;
        }
    }

    private void fleetTable(Section section) {
        heading(section.title);
        info.beginTable(faction,22f,totals?"Batch totals":"Average per fight",w*.46f,"Your side",w*.27f,"Opponent",w*.27f);
        stats(info,section,batch,0,batch,1,totals);
        info.addTable("",0,6f);
    }

    private static String sideName(int side) { return side==0?"Your fleet":"Opposing fleet"; }

    private void weapons(String title,Ranking ranking) {
        boolean fighters=ranking==Ranking.FIGHTERS;
        boolean shown=false;
        for (int side=0;side<2;side++) {
            var weapons=batch.top(side,ranking);
            if (weapons.isEmpty()) continue;
            if (!shown) {
                heading(title);
                info.addPara("Top five per fleet by batch total. Hover for details.",5f);
                shown=true;
            }
            info.addPara(sideName(side),gold,8f);
            if (ranking==Ranking.MISSILES) info.beginTable(faction,22f,"Weapon",w*.34f,"Class",w*.26f,"Missile kills",w*.20f,"Fleet share",w*.20f);
            else info.beginTable(faction,22f,"Weapon",w*.24f,"Class",w*.19f,"Total",w*.13f,
                    "Shields",w*.12f,"Armor",w*.12f,"Hull",w*.12f,"Kills",w*.08f);
            for (var key:weapons) {
                var s=batch.weapons.get(key);
                if (ranking==Ranking.MISSILES) info.addRow(key.name(),batch.label(key.hull()),number(s.interceptions),
                        percent(100d*s.interceptions/batch.totals[side].interceptions));
                else info.addRow(key.name(),batch.label(key.hull()),compact(info,ranking.amount.applyAsDouble(s),w*.13f),
                        compact(info,fighters?s.fighterShields:s.shield,w*.12f),
                        compact(info,fighters?s.fighterArmor:s.armor,w*.12f),
                        compact(info,fighters?s.fighter:s.hull,w*.12f),
                        compact(info,fighters?s.fighterKills:s.kills,w*.08f));
                info.addTooltipToAddedRow(new PerformanceTable.Row(batch.label(key.hull()),key.name(),s,null),
                        TooltipMakerAPI.TooltipLocation.LEFT,false);
            }
            info.addTable("",0,4f);
        }
    }

    private void empWeapons() {
        for (int side=0;side<2;side++) {
            var weapons=batch.topEMP(side);
            if (weapons.isEmpty()) continue;
            info.addPara(sideName(side)+"     /     Top EMP weapons across all classes",gold,10f);
            info.beginTable(faction,22f,"Weapon",w*.30f,"EMP damage",w*.18f,"Fleet share",w*.16f,
                    "EMP disables",w*.18f,"Mixed disables",w*.18f);
            info.addTableHeaderTooltip(3,"Weapon and engine disables from EMP alone.");
            info.addTableHeaderTooltip(4,"Weapon and engine disables from hits that also dealt other damage.");
            for (var weapon:weapons) {
                var hits=weapon.disables();
                info.addRow(weapon.name(),compact(info,weapon.damage(),w*.18f),percent(weapon.share()),
                        hits==null?"-":number(hits.pure()),hits==null?"-":number(hits.mixed()));
            }
            info.addTable("",0,5f);
        }
    }

    private void settings() {
        var s=batch.setup;
        heading("Battle settings");
        info.addPara("%s     /     Battle size %s     /     Objectives %s",6f,gold,batch.control(),""+s.size(),s.objectives());
        deployment(info,batch);
        info.addPara("%s     /     Requested %s     /     Effective %s",4f,gold,
                s.reroll()?"New opponent each fight":"Fixed opponent",s.speed()+"x",
                batch.wallSeconds>0?decimal(batch.effectiveSpeed())+"x":"-");
        if (batch.folder!=null) info.addPara("%s",10f,gold,ExportFiles.location(batch.folder));
        info.addSpacer(8f);
    }
}
