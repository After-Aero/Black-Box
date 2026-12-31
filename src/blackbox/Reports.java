package blackbox;

import blackbox.dcr.CombatDetails;
import blackbox.BatchReport.Fight;
import blackbox.BatchReport.Weapon;
import blackbox.BatchReport.Hull;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import data.scripts.combatanalytics.data.*;
import java.io.IOException;
import java.util.*;

final class Reports {
    final ExportFiles.Folder output;
    private final String settings;
    private final BatchReport report;
    private final ReportTable runs,ships,fleets;
    private final StringBuilder manifest=new StringBuilder();
    private final String[] flagships=new String[2];
    private boolean pendingWeapons,pendingSummary;
    private static final String[] SIDE={"Player","Enemy"};
    private static final String NO_DAMAGE=new Stats().allDamageColumns();
    private static final String METRICS="Ship shields\tShip armor\tShip hull\tShip EMP\tFighter hull\tMissile kills\tShip kills";
    private static final String FLEET=METRICS+"\tShip seconds\tShip hull per deployed minute\tDisabled\tDestroyed\tRetreated\tMicros\tMean airborne\tEMP through shields\tEMP-only weapon disables\tEMP-only engine disables";

    private static final String RUN_METRICS=FLEET+"\tWall seconds\tEffective speed\t"+FleetStats.EXTRA;

    private static final String SETTINGS="Opponent\tOpponent ID\tRuns\tSteps per frame\tPlayer deploy all\tReroll\tObjectives\tBattle size\tAdversary setup\tPlayer source\tPlayer fleet ID\tPlayer Adversary setup\tObjective layout\tPlayer control";
    private static final String SUMMARY=FLEET+"\t"+FleetStats.EXTRA+"\tFights with launchers\tFights with Thrush\t"+BatchSummary.HEADER;
    private static final String ID="Run\tPlayer outcome\tCombat ID\tSide\t";

    Reports(Batch b) {
        report=new BatchReport(b,System.currentTimeMillis());
        String player=b.selectedPlayer || b.playerId!=null?b.playerLabel:"Campaign fleet";
        output=ExportFiles.reports(report.setup.started(),ExportFiles.label(player,36)+" vs "+ExportFiles.label(b.label,36));
        runs=new ReportTable(output,"Data/runs","Run\tOutcome\tCombat ID\tSeconds\tMap seed\tObjectives\tDCR file\tSide\tEnemy deploy all\t"+RUN_METRICS);
        ships=new ReportTable(output,"Data/ships",ID+"Ship ID\tShip\tClass\tDP\tStatus\tDeployed seconds\t"+METRICS+"\t"+Stats.FIGHTERS+"\tHull ID");
        fleets=new ReportTable(output,"Data/fleets",ID+"Commander\tFlagship\tShip ID\tName\tHull\tCR\tHull fraction\tMothballed\tOverride\tCaptain\tLoadout\tFleet group\tGroup commander");
        var options=new StringBuilder();
        row(options,b.label,b.id,b.count,b.speed,b.deploy,b.reroll,b.objectives!=ObjectiveLayout.OFF,report.setup.size(),
                b.opponent.get(0).hasTag(Adversary.APPLIED),b.selectedPlayer?"Picker":"Campaign",
                Objects.toString(b.playerId,""),b.playerTemplates.get(0).hasTag(Adversary.APPLIED)
                        || (!b.selectedPlayer && b.playerId!=null && PlayerFleetSwap.usedAdversarySetup()),b.objectives.label,b.manual?"Manual":"Admiral AI");
        settings=options.substring(0,options.length()-2);
    }

    static String number(int run) { return String.format(Locale.ROOT,"%03d",run); }

    static String cell(Object o) {
        if (o instanceof Number) return o.toString();
        String s=Objects.toString(o,"").replace('\t',' ').replace('\r',' ').replace('\n',' ');
        // A ship name starting with '=' is a formula to a spreadsheet.
        String trimmed=s.stripLeading();
        return !trimmed.isEmpty() && "=+-@".indexOf(trimmed.charAt(0))>=0?"'"+s:s;
    }
    private static double rounded(double value) { return Math.round(value*1000)/1000d; }
    static String values(Object... fields) {
        var row=new StringJoiner("\t");
        for (var field:fields) {
            if (field instanceof Double d) row.add(Double.isFinite(d)?String.valueOf(rounded(d)):"");
            else row.add(field.toString());
        }
        return row.toString();
    }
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
    void manifest(Batch b) {
        // Snapshot loadouts before combat. The ID and outcome only exist on return.
        manifest.setLength(0);
        for (int i=0;i<2;i++) {
            CampaignFleetAPI fleet=i==0?b.context.getPlayerFleet():b.context.getOtherFleet();
            var groups=i==0?b.playerGroups:b.groups;
            var flagship=fleet.getFlagship();
            flagships[i]=flagship==null?null:flagship.getId();
            var commanders=new IdentityHashMap<PersonAPI,String>();
            for(var m:fleet.getFleetData().getMembersListCopy()) {
                var group=groups.get(m.getId());
                row(manifest,SIDE[i],m==flagship?person(fleet.getCommander()):"",m==flagship,m.getId(),
                        m.getShipName(),m.getHullId(),m.getRepairTracker().getBaseCR(),m.getStatus().getHullFraction(),
                        m.isMothballed(),m.getPersonalityOverride(),person(m.getCaptain()),variant(m.getVariant()),
                        group==null?1:group,group==null?"":commanders.computeIfAbsent(m.getFleetCommanderForStats(),Reports::person));
            }
        }
    }

    static class Stats {
        static final String FIGHTERS="Fighter shields\tFighter armor\tFighter damage\tFighter kills";
        double shield,armor,hull,emp,fighter,fighterShields,fighterArmor,deployed;
        int interceptions,kills,fighterKills,disabled,destroyed,retreated;

        void damage(WeaponShipDamage d) {
            if (d.target.hullSize==ShipAPI.HullSize.FIGHTER) {
                fighterShields+=d.shieldDamage;
                fighterArmor+=d.armorDamage;
                fighter+=d.hullDamage;
            } else {
                shield+=d.shieldDamage;
                armor+=d.armorDamage;
                hull+=d.hullDamage;
                emp+=d.empDamage;
                kills+=d.killingBlow;
            }
        }
        void count(WeaponCountingDamage d) {
            interceptions+=d.missileKills;
            fighterKills+=d.fighterKills;
        }
        double shipDamage() { return shield+armor+hull; }
        double fighterDamage() { return fighterShields+fighterArmor+fighter; }
        void add(Stats s) {
            shield+=s.shield; armor+=s.armor; hull+=s.hull; emp+=s.emp; fighter+=s.fighter;
            interceptions+=s.interceptions; kills+=s.kills; deployed+=s.deployed;
            disabled+=s.disabled; destroyed+=s.destroyed; retreated+=s.retreated;
            fighterShields+=s.fighterShields; fighterArmor+=s.fighterArmor; fighterKills+=s.fighterKills;
        }
        void ship(ShipStatus status,double seconds) {
            deployed+=seconds;
            switch(status) {
                case DISABLED -> disabled++;
                case DESTROYED -> destroyed++;
                case RETREATED -> retreated++;
                default -> {}
            }
        }
        String damageColumns() {
            return rounded(shield)+"\t"+rounded(armor)+"\t"+rounded(hull)+"\t"+rounded(emp)+"\t"+rounded(fighter)
                    +"\t"+interceptions+"\t"+kills;
        }
        String fighterColumns() {
            return values(fighterShields,fighterArmor,fighterDamage(),fighterKills);
        }
        String allDamageColumns() { return damageColumns()+"\t"+fighterColumns(); }
    }

    private static int sideIndex(String name) {
        return SIDE[0].equals(name)?0:SIDE[1].equals(name)?1:-1;
    }

    static void includeRows(FleetStats[] stats,String id,String source) {
        for (String line:source.split("\\R")) {
            String[] c=line.split("\t",-1);
            if (!id.equals(c[0])) continue;
            if (c.length==16) {
                int side=sideIndex(c[1]);
                if (side>=0) stats[side].missiles.readRow(c);
            } else if (c.length==17 && !c[8].equalsIgnoreCase("fighter")) {
                int side=sideIndex(c[3]);
                if (side>=0 && SIDE[1-side].equals(c[7])) stats[side].empRow(c);
            }
        }
    }

    private static Stats weapon(Map<Weapon,Stats> fire,Ship source,String name) {
        var key=new Weapon(Hull.of(source),Objects.toString(name,""));
        return fire.computeIfAbsent(key,k->new Stats());
    }
    String score() {
        int wins=report.wins,losses=report.played()-wins;
        return wins+(wins==1?" win":" wins")+" / "+losses+(losses==1?" loss":" losses")
                +(report.played()==0?"":"     ("+rounded(report.winRate())+"% win rate)");
    }

    void incomplete(Batch b,String reason) throws IOException {
        report.interrupted=true;
        if (b.completed==0) return;
        var line=new StringBuilder();
        row(line,b.completed+1,reason,"","",b.seed,b.layout,"","","");
        append(line,"\t".repeat(RUN_METRICS.split("\t").length-1));
        String key=(b.completed+1)+"\t"+cell(reason)+"\t\t";
        try {
            int size=fleets.size(key,manifest);
            runs.commit(line);
            fleets.add(key,manifest,size);
        } catch (IOException error) {
            report.exportIssue="Export incomplete. "+error.getMessage();
            throw error;
        }
    }

    BatchReport.Fight complete(Batch b,CombatResult c,boolean won,String path) throws IOException {
        FleetStats[] battle={new FleetStats(),new FleetStats()};
        Map<String,Stats> byShip=new HashMap<>();
        Map<Weapon,Stats> fire=new HashMap<>();
        for (var d:c.weaponShipDamages) {
            int side=d.source.owner;
            if (side<0 || side>1 || d.target.owner!=1-side || d.isHealing()) continue;
            battle[side].damage(d);
            weapon(fire,d.source,d.weapon).damage(d);
            byShip.computeIfAbsent(d.source.id,key->new Stats()).damage(d);
        }
        if (c.weaponCountingDamages!=null) for(var d:c.weaponCountingDamages) {
            int side=d.source.owner;
            if (side<0 || side>1) continue;
            battle[side].count(d);
            weapon(fire,d.source,d.weapon).count(d);
            byShip.computeIfAbsent(d.source.id,key->new Stats()).count(d);
        }
        var detail=new StringBuilder();
        for (var ship:c.allShips) {
            if (ship.owner<0 || ship.owner>1 || ship.hullSize==ShipAPI.HullSize.FIGHTER) continue;
            double time=b.deployed.getOrDefault(ship.id,0d);
            Stats damage=byShip.get(ship.id);
            battle[ship.owner].field(ship,time,damage);
            row(detail,SIDE[ship.owner],ship.id,ship.name,ship.hullClass,ship.deploymentPoints,ship.status,rounded(time));
            append(detail,(damage==null?NO_DAMAGE:damage.allDamageColumns())+"\t"+cell(ship.hullId));
        }
        var details=CombatDetails.of(c);
        includeRows(battle,c.combatId,details.missiles());
        includeRows(battle,c.combatId,details.emp());
        int run=b.completed+1;
        String result=won?"WIN":"LOSS";
        String key=run+"\t"+result+"\t"+cell(c.combatId)+"\t";
        int fleetSize=fleets.size(key,manifest);
        int shipSize=ships.size(key,detail);
        var lines=new StringBuilder();
        for (int i=0;i<2;i++) {
            row(lines,run,result,c.combatId,rounded(c.combatDurationSeconds),b.seed,b.layout,path,SIDE[i],b.context.enemyDeployAll);
            append(lines,battle[i].columns()+"\t"+rounded(b.wallSeconds)+"\t"+
                    (b.wallSeconds>0?rounded(c.combatDurationSeconds/b.wallSeconds):"")+"\t"+battle[i].extraColumns());
        }
        var fight=Fight.of(won,c.combatDurationSeconds,battle);
        // DCR is on disk. Commit the run before adding its detail or changing any totals.
        runs.commit(lines);
        report.folder=output.path();
        fleets.add(key,manifest,fleetSize);
        ships.add(key,detail,shipSize);
        report.record(c,fight,battle,byShip,b.deployed,fire);
        report.recordSettings(c,flagships,b.wallSeconds,b.context.enemyDeployAll);
        pendingSummary=pendingWeapons=true;
        return fight;
    }

    void checkpoint(boolean last) throws IOException {
        int run=report.played();
        summary();
        // The game counts every rewrite against its session limit. Checkpoint large batches.
        if (run<=20 || run%10==0 || last || ships.hasFullPart() || fleets.hasFullPart()) flush(last);
        Global.getLogger(BlackBox.class).info(output.location()+" "+run+" "+score());
    }

    private void summary() throws IOException {
        var rows=new StringBuilder("Side\tBattles\tWins\tWin %\tBattle seconds\t"+SUMMARY+"\t"+SETTINGS+"\r\n");
        int n=report.played();
        for (int i=0;i<2;i++) {
            int wins=i==0?report.wins:n-report.wins;
            row(rows,SIDE[i],n,wins,rounded(100d*wins/n),rounded(report.seconds));
            var stats=report.totals[i];
            String metrics=stats.columns()+"\t"+stats.extraColumns()+"\t"+stats.missiles.directFights
                    +"\t"+stats.missiles.thrushFights+"\t"+BatchSummary.columns(report.fights,i);
            append(rows,metrics+"\t"+settings);
        }
        output.write("Data/batch.tsv",rows.toString());
        pendingSummary=false;
    }

    private void flush(boolean finished) throws IOException {
        ships.flush();
        fleets.flush();
        weapons(finished);
    }

    private void weapons(boolean finished) throws IOException {
        if (!pendingWeapons) return;
        String header="Side\tClass\tWeapon\t"+METRICS+"\t"+Stats.FIGHTERS+"\tHull ID";
        var rows=new StringBuilder();
        for (var w:report.weapons.keySet().stream().sorted(Comparator.comparingInt(Weapon::side)
                .thenComparing(w->w.hull().name()).thenComparing(w->w.hull().id()).thenComparing(Weapon::name)).toList()) {
            row(rows,SIDE[w.side()],w.hull().name(),w.name());
            append(rows,report.weapons.get(w).allDamageColumns()+"\t"+cell(w.hull().id()));
        }
        // The rankings change size. Only split the final snapshot so an old part can't survive a rewrite.
        if (!finished && header.length()+2+rows.length()>ExportFiles.PART_SIZE) return;
        var table=new ReportTable(output,"Data/weapons",header);
        table.add("",rows);
        table.flush();
        pendingWeapons=false;
    }

    BatchReport result() { return report; }

    private interface Write { void save() throws IOException; }

    private void finishFile(Write write) {
        try {
            write.save();
        } catch (IOException | RuntimeException error) {
            Global.getLogger(BlackBox.class).error("Could not finish the batch tables",error);
            report.exportIssue=Objects.toString(report.exportIssue,"Export incomplete.")+" "+error.getMessage();
        }
    }

    String finish(int completed) {
        if (completed==0) return report.exportIssue==null?"No battles completed in this batch.":report.exportIssue;
        if (report.played()!=completed) return report.exportIssue="Export interrupted. Check Data/runs.tsv for saved fights.";
        // Retry each outstanding file independently. One unwritable table must not block the rest.
        finishFile(runs::flush);
        if (pendingSummary) finishFile(this::summary);
        finishFile(ships::flush);
        finishFile(fleets::flush);
        finishFile(()->weapons(true));
        if (report.exportIssue!=null) return report.exportIssue;
        try {
            output.write("Report.html",new HtmlReport(report).render());
            return "Open Report.html for the summary, Data for the tables or DCR for individual fights.";
        } catch (IOException | RuntimeException | LinkageError error) {
            Global.getLogger(BlackBox.class).warn("Could not write Report.html",error);
            return report.exportIssue="Could not create Report.html. The tables in Data and combat reports in DCR are saved.";
        }
    }

    private static void append(StringBuilder rows,String columns) {
        rows.setLength(rows.length()-2);
        rows.append('\t').append(columns).append("\r\n");
    }
}
