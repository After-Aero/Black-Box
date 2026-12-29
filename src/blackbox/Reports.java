package blackbox;

import blackbox.dcr.ReportRows;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import data.scripts.combatanalytics.data.*;
import java.util.*;

final class Reports {
    String prefix;
    private final StringBuilder runs=new StringBuilder();
    private final Map<String,Stats> weapons=new TreeMap<>();
    private final Stats[] totals={new Stats(),new Stats()};
    private int wins,played;
    private double seconds;
    private static final String[] SIDE={"Player","Enemy"};
    private static final String NO_DAMAGE=new Stats().damageColumns();
    private static final int PART_SIZE=900_000;
    private static final String METRICS="Ship shields\tShip armor\tShip hull\tShip EMP\tFighter hull\tMissile kills\tShip kills";
    private static final String FLEET=METRICS+"\tShip seconds\tShip hull per deployed minute\tDisabled\tDestroyed\tRetreated\tMicros\tMean airborne\tEMP through shields\tEMP-only weapon disables\tEMP-only engine disables";

    Reports(Batch b) throws Exception {
        row(runs,"Run","Outcome","Combat ID","Seconds","Map seed","Objectives","DCR file","Side","Enemy deploy all");
        append(runs,FLEET+"\tWall seconds\tEffective speed");
        StringBuilder settings=new StringBuilder();
        row(settings,"Opponent","Opponent ID","Runs","Steps per frame","Player deploy all","Reroll","Objectives","Battle size","Adversary setup","Player source","Player fleet ID","Player Adversary setup","Objective layout");
        row(settings,b.label,b.id,b.count,b.speed,b.deploy,b.reroll,b.objectives!=ObjectiveLayout.OFF,Global.getSettings().getBattleSize(),
                b.opponent.get(0).hasTag(Adversary.APPLIED),b.selectedPlayer?"Picker":"Campaign",
                Objects.toString(b.playerId,""),b.playerTemplates.get(0).hasTag(Adversary.APPLIED)
                        || (!b.selectedPlayer && b.playerId!=null && PlayerFleetSwap.usedAdversarySetup()),b.objectives.label);
        long timestamp=System.currentTimeMillis();
        prefix=BlackBox.FOLDER+"/"+timestamp+"/";
        try { write("settings",settings); }
        catch (java.io.IOException missingDirectory) {
            prefix=BlackBox.FOLDER+"_"+timestamp+"_";
            write("settings",settings);
        }
    }

    private void write(String name, StringBuilder data) throws Exception {
        if (data.length()>PART_SIZE) writeParts(name,data.toString());
        else Global.getSettings().writeTextFileToCommon(prefix+name+".tsv",data.toString());
    }
    String writeParts(String name,String tsv) throws Exception {
        int start=0,part=0;
        while(start<tsv.length()) {
            // Leave room under the game's size limit and keep each row in one file.
            int end=Math.min(start+PART_SIZE,tsv.length());
            if (end<tsv.length()) end=tsv.lastIndexOf('\n',end-1)+1;
            if (end<=start) throw new IllegalStateException("Single report row exceeds file limit");
            String file=prefix+name+String.format(Locale.ROOT,"_part%03d.tsv",++part);
            Global.getSettings().writeTextFileToCommon(file,tsv.substring(start,end));
            start=end;
        }
        return "saves/common/"+prefix+name+"_part001.tsv through part"+String.format(Locale.ROOT,"%03d",part);
    }
    static String cell(Object o) {
        if (o instanceof Number) return o.toString();
        String s=Objects.toString(o,"").replace('\t',' ').replace('\r',' ').replace('\n',' ');
        // A ship name starting with '=' is a formula to a spreadsheet.
        String trimmed=s.stripLeading();
        return !trimmed.isEmpty() && "=+-@".indexOf(trimmed.charAt(0))>=0?"'"+s:s;
    }
    private static double rounded(double value) { return Math.round(value*1000)/1000d; }
    private static void row(StringBuilder dest,Object... fields) {
        for (int i=0;i<fields.length;i++) {
            if (i>0) dest.append('\t');
            dest.append(cell(fields[i]));
        }
        dest.append("\r\n");
    }
    private static String person(PersonAPI p) {
        if (p==null || p.isDefault()) return "";
        StringJoiner skills=new StringJoiner(", ");
        for (var skill:p.getStats().getSkillsCopy()) if(skill.getLevel()>0)
            skills.add(skill.getSkill().getId()+"="+skill.getLevel());
        return p.getName().getFullName()+" / "+p.getPersonalityAPI().getId()+" / L"+p.getStats().getLevel()
                +" / "+Objects.toString(p.getAICoreId(),"")+" / "+skills;
    }
    private static String variant(ShipVariantAPI v) {
        var guns=new TreeMap<String,String>();
        for (String slot:v.getFittedWeaponSlots()) guns.put(slot,v.getWeaponId(slot));
        var groups=new ArrayList<String>();
        for (var group:v.getWeaponGroups()) groups.add(group.getType()+(group.isAutofireOnByDefault()?" auto ":" manual ")+group.getSlots());
        StringBuilder out=new StringBuilder().append(v.getHullVariantId()).append(" | vents=").append(v.getNumFluxVents())
                .append(" caps=").append(v.getNumFluxCapacitors()).append(" | ").append(guns).append(" | groups=").append(groups)
                .append(" | autoAssign=").append(v.isMayAutoAssignWeapons()).append(" | wings=").append(v.getWings()).append(" | mods=").append(v.getHullMods())
                .append(" | permanent=").append(v.getPermaMods()).append(" | smods=").append(v.getSMods())
                .append(" | enhanced=").append(v.getSModdedBuiltIns()).append(" | suppressed=").append(v.getSuppressedMods())
                .append(" | tags=").append(v.getTags());
        if (v.getStationModules()!=null) for (String key:v.getModuleSlots()) {
            var module=v.getModuleVariant(key);
            if (module!=null) out.append(" | module ").append(key).append(" [").append(variant(module)).append("]");
        }
        return out.toString();
    }
    void manifest(Batch b) throws Exception {
        StringBuilder file=new StringBuilder();
        row(file,"Side","Commander","Flagship","Ship ID","Name","Hull","CR","Hull fraction","Mothballed","Override","Captain","Loadout","Fleet group","Group commander");
        for (int i=0;i<2;i++) {
            CampaignFleetAPI fleet=i==0?b.context.getPlayerFleet():b.context.getOtherFleet();
            var groups=i==0?b.playerGroups:b.groups;
            var flagship=fleet.getFlagship();
            var commanders=new IdentityHashMap<PersonAPI,String>();
            for(var m:fleet.getFleetData().getMembersListCopy()) {
                var group=groups.get(m.getId());
                row(file,SIDE[i],m==flagship?person(fleet.getCommander()):"",m==flagship,m.getId(),
                        m.getShipName(),m.getHullId(),m.getRepairTracker().getBaseCR(),m.getStatus().getHullFraction(),
                        m.isMothballed(),m.getPersonalityOverride(),person(m.getCaptain()),variant(m.getVariant()),
                        group==null?1:group,group==null?"":commanders.computeIfAbsent(m.getFleetCommanderForStats(),Reports::person));
            }
        }
        write((b.completed+1)+"_fleets",file);
    }

    static final class Stats {
        double shield,armor,hull,emp,fighter,deployed,airtime,pierce;
        int interceptions,kills,disabled,destroyed,retreated,micros,weapons,engines;
        void damage(WeaponShipDamage d) {
            if (d.target.hullSize==ShipAPI.HullSize.FIGHTER) fighter+=d.hullDamage;
            else {
                shield+=d.shieldDamage;
                armor+=d.armorDamage;
                hull+=d.hullDamage;
                emp+=d.empDamage;
                kills+=d.killingBlow;
            }
        }
        void add(Stats s) {
            shield+=s.shield; armor+=s.armor; hull+=s.hull; emp+=s.emp; fighter+=s.fighter;
            interceptions+=s.interceptions; kills+=s.kills; deployed+=s.deployed;
            disabled+=s.disabled; destroyed+=s.destroyed; retreated+=s.retreated;
            micros+=s.micros; airtime+=s.airtime; pierce+=s.pierce; weapons+=s.weapons; engines+=s.engines;
        }
        String damageColumns() {
            return rounded(shield)+"\t"+rounded(armor)+"\t"+rounded(hull)+"\t"+rounded(emp)+"\t"+rounded(fighter)
                    +"\t"+interceptions+"\t"+kills;
        }
        String columns(double seconds) {
            return damageColumns()+"\t"+rounded(deployed)+"\t"+(deployed==0?"":rounded(hull*60/deployed))
                    +"\t"+disabled+"\t"+destroyed+"\t"+retreated+"\t"+micros+"\t"+(seconds==0?"":rounded(airtime/seconds))
                    +"\t"+rounded(pierce)+"\t"+weapons+"\t"+engines;
        }
    }

    private static int sideIndex(String name) {
        return SIDE[0].equals(name)?0:SIDE[1].equals(name)?1:-1;
    }

    static void includeRows(Stats[] stats,String id,String source) {
        for (String line:source.split("\\R")) {
            String[] c=line.split("\t",-1);
            if (!id.equals(c[0])) continue;
            if (c.length==16 && c[2].equals("Fleet") && c[6].equals("Direct launchers")) {
                int side=sideIndex(c[1]);
                if (side<0) continue;
                var s=stats[side];
                s.micros+=Integer.parseInt(c[7]);
                s.airtime+=Double.parseDouble(c[11]);
            }
            if (c.length==17 && !c[8].equalsIgnoreCase("fighter")) {
                // EMP arcs can come from nowhere. Count fire between the two fleets only.
                int side=sideIndex(c[3]);
                if (side<0 || !SIDE[1-side].equals(c[7])) continue;
                var s=stats[side];
                if (c[10].equals("Through shield")) s.pierce+=Double.parseDouble(c[12]);
                s.weapons+=Integer.parseInt(c[13]);
                s.engines+=Integer.parseInt(c[14]);
            }
        }
    }

    private Stats weapon(Ship source,String name) {
        String key=SIDE[source.owner]+"\t"+cell(source.hullClass)+"\t"+cell(name);
        return weapons.computeIfAbsent(key,k->new Stats());
    }
    String score() {
        int losses=played-wins;
        return wins+(wins==1?" win":" wins")+" / "+losses+(losses==1?" loss":" losses")
                +(played==0?"":"     ("+rounded(100d*wins/played)+"% win rate)");
    }
    void incomplete(Batch b,String reason) throws Exception {
        row(runs,b.completed+1,reason,"","",b.seed,b.layout,"","","");
        append(runs,"\t".repeat(FLEET.split("\t").length+1));
        write("runs",runs);
    }
    void complete(Batch b,CombatResult c,boolean won,String path) throws Exception {
        Stats[] battle={new Stats(),new Stats()};
        Map<String,Stats> ships=new HashMap<>();
        for (var d:c.weaponShipDamages) {
            int side=d.source.owner;
            if (side<0 || side>1 || d.target.owner!=1-side || d.isHealing()) continue;
            battle[side].damage(d);
            weapon(d.source,d.weapon).damage(d);
            ships.computeIfAbsent(d.source.id,key->new Stats()).damage(d);
        }
        if (c.weaponCountingDamages!=null) for(var d:c.weaponCountingDamages) {
            int side=d.source.owner;
            if (side<0 || side>1) continue;
            battle[side].interceptions+=d.missileKills;
            weapon(d.source,d.weapon).interceptions+=d.missileKills;
            ships.computeIfAbsent(d.source.id,key->new Stats()).interceptions+=d.missileKills;
        }
        var detail=new StringBuilder();
        row(detail,"Combat ID","Side","Ship ID","Ship","Class","DP","Status","Deployed seconds");
        append(detail,METRICS);
        for (var ship:c.allShips) {
            if (ship.owner<0 || ship.owner>1 || ship.hullSize==ShipAPI.HullSize.FIGHTER) continue;
            Stats s=battle[ship.owner];
            double time=b.deployed.getOrDefault(ship.id,0d);
            s.deployed+=time;
            switch(ship.status) {
                case DISABLED -> s.disabled++;
                case DESTROYED -> s.destroyed++;
                case RETREATED -> s.retreated++;
                default -> {}
            }
            row(detail,c.combatId,SIDE[ship.owner],ship.id,ship.name,ship.hullClass,ship.deploymentPoints,ship.status,rounded(time));
            Stats damage=ships.get(ship.id);
            append(detail,damage==null?NO_DAMAGE:damage.damageColumns());
        }
        write((played+1)+"_ships",detail);
        includeRows(battle,c.combatId,ReportRows.missiles(c.combatId));
        includeRows(battle,c.combatId,ReportRows.emp(c.combatId));
        played++;
        if (won) wins++;
        seconds+=c.combatDurationSeconds;
        for (int i=0;i<2;i++) {
            totals[i].add(battle[i]);
            row(runs,played,won?"WIN":"LOSS",c.combatId,rounded(c.combatDurationSeconds),b.seed,b.layout,path,SIDE[i],b.context.enemyDeployAll);
            append(runs,battle[i].columns(c.combatDurationSeconds)+"\t"+rounded(b.wallSeconds)+"\t"+
                    (b.wallSeconds>0?rounded(c.combatDurationSeconds/b.wallSeconds):""));
        }
        write("runs",runs);
        var summary=new StringBuilder();
        row(summary,"Side","Battles","Wins","Win %","Battle seconds");
        append(summary,FLEET);
        for (int i=0;i<2;i++) {
            int w=i==0?wins:played-wins;
            row(summary,SIDE[i],played,w,rounded(100d*w/played),rounded(seconds));
            append(summary,totals[i].columns(seconds));
        }
        write("summary",summary);
        var table=new StringBuilder();
        row(table,"Side","Class","Weapon");
        append(table,METRICS);
        weapons.forEach((key,s)->table.append(key).append('\t').append(s.damageColumns()).append("\r\n"));
        write("weapons",table);
        Global.getLogger(BlackBox.class).info(prefix+" "+played+" "+score()+" DCR "+path);
    }
    private static void append(StringBuilder rows,String columns) {
        rows.setLength(rows.length()-2);
        rows.append('\t').append(columns).append("\r\n");
    }
}
