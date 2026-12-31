package blackbox;

import com.fs.starfarer.api.fleet.FleetMemberAPI;
import java.util.*;
import org.json.*;

// RC10's unindexed getter averages all modules, but the unindexed setter only writes the parent.
record ShipCondition(String slot,float hull,boolean detached,boolean lost,float[][] armor) {
    private static ShipCondition[] capture(FleetMemberAPI member) {
        var status=member.getStatus();
        var parts=new ShipCondition[status.getNumStatuses()];
        var slots=slots(member,parts.length);
        for (int i=0;i<parts.length;i++)
            parts[i]=new ShipCondition(i==0?"":slots.get(i-1),status.getHullFraction(i),
                    status.isDetached(i),status.isPermaDetached(i),status.getArmorCellFractions(i));
        return parts;
    }

    private static List<String> slots(FleetMemberAPI member,int count) {
        if (count==1) return List.of();
        if (member.isFighterWing()) {
            var fighters=new ArrayList<String>();
            for (int i=1;i<count;i++) fighters.add(String.valueOf(i));
            return fighters;
        }
        var slots=member.getVariant().getModuleSlots();
        if (slots.size()+1!=count) throw new IllegalArgumentException("Module count changed on "+member.getShipName()+".");
        return slots;
    }

    static void copy(FleetMemberAPI from,FleetMemberAPI to) {
        var source=from.getStatus();
        var target=to.getStatus();
        if (source.getNumStatuses()==1 && target.getNumStatuses()==1 && source.getArmorCellFractions(0)==null) {
            target.setHullFraction(0,source.getHullFraction(0));
            target.setDetached(0,source.isDetached(0));
            target.setPermaDetached(0,source.isPermaDetached(0));
            return;
        }
        apply(to,capture(from));
    }

    static void save(FleetMemberAPI member,Map<String,Object> row) {
        var parts=capture(member);
        row.put("hull",parts[0].hull);
        if (parts.length==1 && parts[0].armor==null && !parts[0].detached && !parts[0].lost) return;
        var data=new ArrayList<Map<String,Object>>();
        for (var part:parts) {
            var fields=new LinkedHashMap<String,Object>();
            fields.put("slot",part.slot);
            fields.put("hull",part.hull);
            if (part.detached) fields.put("detached",true);
            if (part.lost) fields.put("lost",true);
            if (part.armor!=null) fields.put("armor",part.armor);
            data.add(fields);
        }
        row.put("condition",data);
    }

    static void restore(FleetMemberAPI member,JSONObject row) throws JSONException {
        var status=member.getStatus();
        if (!row.has("condition")) {
            if (status.getNumStatuses()!=1)
                throw new IllegalArgumentException("Missing module damage data for "+member.getShipName()+". Save the fleet again.");
            status.setHullFraction(0,(float)row.getDouble("hull"));
            return;
        }
        var data=row.getJSONArray("condition");
        var parts=new ShipCondition[data.length()];
        for (int i=0;i<parts.length;i++) {
            var fields=data.getJSONObject(i);
            float[][] armor=null;
            if (fields.has("armor")) {
                var grid=fields.getJSONArray("armor");
                armor=new float[grid.length()][];
                for (int x=0;x<armor.length;x++) {
                    var column=grid.getJSONArray(x);
                    armor[x]=new float[column.length()];
                    for (int y=0;y<armor[x].length;y++) {
                        float value=(float)column.getDouble(y);
                        if (!(value>=0 && value<=1)) throw new IllegalArgumentException("Invalid armor on "+member.getShipName()+".");
                        armor[x][y]=value;
                    }
                }
            }
            parts[i]=new ShipCondition(fields.getString("slot"),(float)fields.getDouble("hull"),
                    fields.optBoolean("detached"),fields.optBoolean("lost"),armor);
        }
        apply(member,parts);
    }

    private static void apply(FleetMemberAPI member,ShipCondition[] parts) {
        var status=member.getStatus();
        if (status.getNumStatuses()!=parts.length) throw new IllegalArgumentException("Module count changed on "+member.getShipName()+".");
        var slots=slots(member,parts.length);
        // Only on a new member. disable() allocates correctly sized, writable armor grids in RC10.
        boolean armor=false;
        for (var part:parts) if (part.armor!=null) armor=true;
        if (armor) status.disable();
        for (int i=0;i<parts.length;i++) {
            var part=parts[i];
            if (!part.slot.equals(i==0?"":slots.get(i-1)))
                throw new IllegalArgumentException("Module slots changed on "+member.getShipName()+".");
            if (armor) part.fill(status.getArmorCellFractions(i),member);
            status.setHullFraction(i,part.hull);
            status.setDetached(i,part.detached);
            status.setPermaDetached(i,part.lost);
        }
        if (armor) {
            status.repairArmorAllCells(0f); // Release intact grids without repairing a damaged cell.
            status.resetDamageTaken();
        }
    }

    private void fill(float[][] grid,FleetMemberAPI member) {
        if (grid==null || (armor!=null && armor.length!=grid.length))
            throw new IllegalArgumentException("Armor grid changed on "+member.getShipName()+".");
        for (int x=0;x<grid.length;x++) {
            if (armor==null) Arrays.fill(grid[x],1f);
            else {
                if (armor[x].length!=grid[x].length) throw new IllegalArgumentException("Armor grid changed on "+member.getShipName()+".");
                System.arraycopy(armor[x],0,grid[x],0,grid[x].length);
            }
        }
    }
}
