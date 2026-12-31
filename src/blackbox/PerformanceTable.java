package blackbox;

import blackbox.BatchReport.ClassStats;
import blackbox.Reports.Stats;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import java.util.*;
import static blackbox.BatchIntel.*;
import static blackbox.PerformanceTable.Column.*;

final class PerformanceTable {
    enum Column {
        CLASS("Class",1.85f), WEAPON("Weapon",2.05f), FIELD("Fielded"), SURVIVE("Survival",1.15f),
        TIME("Time"), DAMAGE("Damage",1.2f), RATE("Dmg/min",1.2f), KILLS("Kills",.8f), MISSILES("Missiles",1.15f),
        SHIELD("Shield"), ARMOR("Armor"), HULL("Hull"), EMP("EMP"), FIGHTER("Fighters",1.1f);

        final String label;
        final float weight;
        Column(String label) { this(label,1f); }
        Column(String label,float weight) { this.label=label; this.weight=weight; }
    }

    private static final Column[] SHIPS={CLASS,FIELD,SURVIVE,TIME,DAMAGE,RATE,KILLS,MISSILES};
    private static final Column[] WEAPONS={CLASS,WEAPON,SHIELD,ARMOR,HULL,EMP,FIGHTER,KILLS,MISSILES};
    private Column sort=RATE;
    private boolean descending=true;

    void reset(boolean weapons) {
        sort=weapons?CLASS:RATE;
        descending=!weapons;
    }
    void sortBy(Column column) {
        descending=column==sort?!descending:column!=CLASS && column!=WEAPON;
        sort=column;
    }

    record Row(String hull,String weapon,Stats stats,ClassStats group) implements TooltipMakerAPI.TooltipCreator {
        double value(Column column) {
            return switch (column) {
                case FIELD -> group.fielded;
                case SURVIVE -> group.survival();
                case TIME -> stats.deployed/group.fielded;
                case DAMAGE -> group.perShip();
                case RATE -> group.perMinute();
                case SHIELD -> stats.shield;
                case ARMOR -> stats.armor;
                case HULL -> stats.hull;
                case EMP -> stats.emp;
                case FIGHTER -> stats.fighterDamage();
                case KILLS -> stats.kills;
                case MISSILES -> stats.interceptions;
                default -> throw new IllegalArgumentException("Expected numeric column");
            };
        }

        String cell(Column column,TooltipMakerAPI info,float width) {
            if (column==CLASS || column==WEAPON)
                return info.shortenString(column==CLASS?hull:weapon,width-10);
            double v=value(column);
            if (column==SURVIVE) return decimal(v)+"%";
            if (column==TIME) return BatchSummary.time(v);
            return compact(info,v,width);
        }

        @Override public boolean isTooltipExpandable(Object param) { return false; }
        @Override public float getTooltipWidth(Object param) { return 290f; }
        @Override public void createTooltip(TooltipMakerAPI tip,boolean expanded,Object param) {
            tip.addPara(group==null?weapon+" / "+hull:hull,Misc.getHighlightColor(),0);
            if (group!=null) {
                tip.addPara("Ships fielded     "+number(group.fielded),6);
                tip.addPara(stats.disabled+" disabled, "+stats.destroyed+" destroyed, "+stats.retreated+" retreated.",4);
                tip.addPara("Average time deployed     "+BatchSummary.time(value(TIME)),4);
                tip.addPara("Damage per ship     "+number(group.perShip()),4);
                tip.addPara("Damage per deployed minute     "+number(group.perMinute()),4);
            }
            tip.addPara("Batch totals",Misc.getHighlightColor(),8);
            tip.addPara("Shields     "+number(stats.shield)+"\nArmor     "+number(stats.armor)+"\nHull     "+number(stats.hull)+
                    "\nEMP     "+number(stats.emp)+"\nFighter hull     "+number(stats.fighter),4);
            if (stats.fighterDamage()>0 || stats.fighterKills>0)
                tip.addPara("Fighter shields     "+number(stats.fighterShields)+"\nFighter armor     "+number(stats.fighterArmor)+
                        "\nFighter damage     "+number(stats.fighterDamage())+"\nFighter kills     "+number(stats.fighterKills),4);
            tip.addPara("Ship kills     "+number(stats.kills)+"\nMissiles intercepted     "+number(stats.interceptions),4);
        }
    }

    static String compact(TooltipMakerAPI info,double v,float width) {
        String text=number(v);
        if (info.computeStringWidth(text)<=width-10) return text;
        if (v>=1_000_000) return decimal(v/1_000_000)+"M";
        if (v>=1000) return decimal(v/1000)+"k";
        return text;
    }

    List<Row> rows(BatchReport report,int side,boolean weapons) {
        var rows=new ArrayList<Row>();
        if (weapons) {
            report.weapons.forEach((key,stats)->{
                if (key.side()==side) rows.add(new Row(report.label(key.hull()),key.name(),stats,null));
            });
        } else {
            report.ships.forEach((key,group)->{
                if (key.side()==side) rows.add(new Row(report.label(key),"",group.total,group));
            });
        }
        Comparator<Row> order=switch(sort) {
            case CLASS -> Comparator.comparing(Row::hull,String.CASE_INSENSITIVE_ORDER);
            case WEAPON -> Comparator.comparing(Row::weapon,String.CASE_INSENSITIVE_ORDER);
            default -> Comparator.comparingDouble(row->row.value(sort));
        };
        if (descending) order=order.reversed();
        if (sort==RATE) order=Comparator.<Row,Boolean>comparing(row->row.stats.deployed<=0).thenComparing(order);
        rows.sort(order.thenComparing(Row::hull).thenComparing(Row::weapon));
        return rows;
    }

    void show(CustomPanelAPI panel,float width,float height,List<Row> rows,int page,String title,boolean weapons) {
        var columns=weapons?WEAPONS:SHIPS;
        var caption=panel.createUIElement(width,22,false);
        String order=sort==CLASS || sort==WEAPON?(descending?"Z to A":"A to Z"):(descending?"highest first":"lowest first");
        String suffix="     /     "+sort.label+", "+order;
        caption.addPara(caption.shortenString(title,Math.max(40,width-caption.computeStringWidth(suffix)-10))+suffix,0f);
        panel.addUIElement(caption).inTL(0,63);

        // Native Intel tables don't expose sort events. Put a button over each column.
        float weight=0;
        for (var c:columns) weight+=c.weight;
        float[] widths=new float[columns.length];
        Object[] headers=new Object[columns.length*2];
        float x=0;
        for (int i=0;i<columns.length;i++) {
            var c=columns[i];
            widths[i]=width*c.weight/weight;
            headers[i*2]=c.label;
            headers[i*2+1]=widths[i];
            button(panel,c.label,c,x,86,widths[i]-2,c==sort);
            x+=widths[i];
        }

        var info=panel.createUIElement(width+15,height-114,true);
        info.beginTable2(Global.getSector().getPlayerFaction(),23f,false,false,headers);
        for (int n=page*PAGE;n<Math.min(rows.size(),(page+1)*PAGE);n++) {
            var row=rows.get(n);
            var cells=new Object[columns.length];
            for (int i=0;i<cells.length;i++) cells[i]=row.cell(columns[i],info,widths[i]);
            info.addRow(cells);
            info.addTooltipToAddedRow(row,TooltipMakerAPI.TooltipLocation.LEFT,false);
        }
        info.addTable(weapons?"No weapon activity recorded.":"No ships deployed.",0,0);
        info.addPara("Click a column to sort. Click again to reverse. Hover over a row for the full breakdown.",8f);
        if (weapons) {
            info.addPara("Totals by ship class and weapon. The last three columns show damage to fighters (shields, armor and hull), ship kills and missiles intercepted.",5f);
        } else {
            info.addPara("Time and damage are averages per ship fielded. Damage includes shields, armor and hull. Dmg/min uses time deployed.",5f);
            info.addPara("The last two columns count ship kills and missiles intercepted across the whole batch.",5f);
            info.addPara("Survival includes retreats. Ships that never deployed are excluded.",5f);
        }
        panel.addUIElement(info).inTL(0,114);
    }
}
