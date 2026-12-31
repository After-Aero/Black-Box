package blackbox;

import blackbox.Reports.Stats;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.ShipAPI;
import data.scripts.combatanalytics.data.CombatResult;
import data.scripts.combatanalytics.data.ShipStatus;
import data.scripts.combatanalytics.data.Ship;
import java.util.*;
import java.util.function.ToDoubleFunction;

// Keep the numbers. A Batch also owns the fleets, battle context and TSV buffers.
final class BatchReport {
    record Setup(long started,String player,String opponent,int requested,int size,int speed,
                 String objectives,boolean deploy,boolean reroll) {}
    record Side(int disabled,int destroyed,int retreated,int dpLost,int peak,int fieldedDP) {
        double lossPercent() { return fieldedDP>0?100d*dpLost/fieldedDP:Double.NaN; }
        int lost() { return disabled+destroyed; }
        static Side of(FleetStats s) {
            return new Side(s.disabled,s.destroyed,s.retreated,s.lostDP,s.missiles.coveredFights>0?s.missiles.peak:-1,s.fieldedDP);
        }
    }
    record Fight(boolean won,double seconds,Side player,Side enemy) {
        static Fight of(boolean won,double seconds,FleetStats[] battle) {
            return new Fight(won,seconds,Side.of(battle[0]),Side.of(battle[1]));
        }
        Side side(int index) { return index==0?player:enemy; }
        boolean wonBy(int index) { return index==0?won:!won; }
    }
    record Hull(int side,String name,String id) {
        Hull {
            if (id==null || id.isBlank()) id="";
            if (name==null || name.isBlank()) name=id.isBlank()?"Unknown":id;
        }

        static Hull of(Ship ship) { return new Hull(ship.owner,ship.hullClass,ship.hullId); }

        // DCR can omit an ID. Only those records fall back to the class name.
        @Override public boolean equals(Object other) {
            return other instanceof Hull h && side==h.side && id.equals(h.id) && (!id.isEmpty() || name.equals(h.name));
        }
        @Override public int hashCode() { return 31*side+(id.isEmpty()?name:id).hashCode(); }

        static Set<String> collisions(Collection<Hull> hulls) {
            var first=new HashMap<String,String>();
            var names=new HashSet<String>();
            for (var h:hulls) {
                String id=first.putIfAbsent(h.name,h.id);
                if (id!=null && !id.equals(h.id)) names.add(h.name);
            }
            return names;
        }

        String label(Set<String> collisions) {
            if (!collisions.contains(name)) return name;
            return name+" ["+(id.isEmpty()?"unknown ID":id)+"]";
        }
    }
    record Weapon(Hull hull,String name) {
        int side() { return hull.side(); }
    }

    static final class ClassStats {
        final Stats total=new Stats();
        int fielded;
        double survival() { return 100d*(fielded-total.disabled-total.destroyed)/fielded; }
        double damage() { return total.shipDamage(); }
        double perShip() { return damage()/fielded; }
        double perMinute() { return total.deployed>0?60*damage()/total.deployed:Double.NaN; }
    }

    final Setup setup;
    final String[] flagships=new String[2];
    String folder,voice,enemyDeploy,exportIssue;
    boolean manual,interrupted;
    double wallSeconds;
    final List<Fight> fights=new ArrayList<>();
    final FleetStats[] totals={new FleetStats(),new FleetStats()};
    final Map<Hull,ClassStats> ships=new HashMap<>();
    final Map<Weapon,Stats> weapons=new HashMap<>();
    private Set<String> collisions;
    int wins;
    double seconds,winSeconds;
    int lossesInWins;

    BatchReport(Setup setup) { this.setup=setup; }

    BatchReport(Batch b,long started) {
        this(new Setup(started,b.playerLabel,b.label,b.count,Global.getSettings().getBattleSize(),
                b.speed,b.objectives.label,b.deploy,b.reroll));
        manual=b.manual;
    }

    int played() { return fights.size(); }
    double winRate() { return 100d*wins/played(); }
    boolean partial() { return played()<setup.requested; }

    void recordSettings(CombatResult combat,String[] ids,double elapsed,boolean deploy) {
        if (voice==null) voice=MenuGreetings.report(combat.combatId);
        wallSeconds+=elapsed;
        enemyDeploy=consistent(enemyDeploy,deploy?"On":"Off");
        String[] names={"None","None"};
        for (var ship:combat.allShips) {
            int side=ship.owner;
            if (side<0 || side>1 || ids[side]==null || !ids[side].equals(ship.id)) continue;
            String name=Objects.toString(ship.name,""),hull=Objects.toString(ship.hullClass,"");
            names[side]=hull.isBlank()?name:name.isBlank()?hull:name+" ("+hull+")";
        }
        for (int i=0;i<2;i++) flagships[i]=consistent(flagships[i],names[i]);
    }

    private static String consistent(String current,String next) {
        return current==null || current.equals(next)?next:"Varies by fight";
    }

    String control() { return manual?"Manual":"Admiral AI"; }
    double effectiveSpeed() { return wallSeconds>0?seconds/wallSeconds:Double.NaN; }

    void add(Fight fight) {
        fights.add(fight);
        seconds+=fight.seconds;
        if (fight.won) {
            wins++;
            winSeconds+=fight.seconds;
            lossesInWins+=fight.player.lost();
        }
    }

    Fight record(CombatResult combat,Fight fight,FleetStats[] battle,Map<String,Stats> damage,
                 Map<String,Double> deployed,Map<Weapon,Stats> fire) {
        for (int i=0;i<2;i++) totals[i].addFight(battle[i]);
        collisions=null;
        fire.forEach((key,value)->weapons.computeIfAbsent(key,k->new Stats()).add(value));
        for (var ship:combat.allShips) {
            if (ship.owner<0 || ship.owner>1 || ship.hullSize==ShipAPI.HullSize.FIGHTER
                    || ship.status==ShipStatus.NOT_FIELDED) continue;
            var group=ships.computeIfAbsent(Hull.of(ship),k->new ClassStats());
            group.fielded++;
            var hits=damage.get(ship.id);
            if (hits!=null) group.total.add(hits);
            group.total.ship(ship.status,deployed.getOrDefault(ship.id,0d));
        }
        add(fight);
        return fight;
    }

    String label(Hull hull) {
        if (collisions==null) {
            var keys=new HashSet<>(ships.keySet());
            for (var w:weapons.keySet()) keys.add(w.hull());
            collisions=Hull.collisions(keys);
        }
        return hull.label(collisions);
    }

    List<Map.Entry<Hull,ClassStats>> classes(int side) {
        return ships.entrySet().stream().filter(e->e.getKey().side()==side)
                .sorted(Map.Entry.<Hull,ClassStats>comparingByValue(Comparator.comparingDouble(ClassStats::damage)).reversed()
                        .thenComparing(e->label(e.getKey()))).toList();
    }

    enum Ranking {
        SHIPS(Stats::shipDamage), FIGHTERS(Stats::fighterDamage), MISSILES(s->s.interceptions);
        final ToDoubleFunction<Stats> amount;
        Ranking(ToDoubleFunction<Stats> amount) { this.amount=amount; }
    }

    List<Weapon> top(int side,Ranking ranking) {
        var amount=ranking.amount;
        return weapons.keySet().stream().filter(w->w.side()==side && amount.applyAsDouble(weapons.get(w))>0)
                .sorted(Comparator.<Weapon>comparingDouble(w->amount.applyAsDouble(weapons.get(w))).reversed()
                        .thenComparing(Weapon::name).thenComparing(w->label(w.hull()))).limit(5).toList();
    }

    record EmpWeapon(String name,double damage,double share,FleetStats.Disables disables) {}

    // EMP contacts identify the weapon across all classes. Other rankings keep the hull and weapon together.
    List<EmpWeapon> topEMP(int side) {
        var fleet=totals[side];
        if (fleet.emp<=0) return List.of();
        var damage=new TreeMap<String,Double>();
        weapons.forEach((w,s)->{
            if (w.side()==side && s.emp>0) damage.merge(w.name(),s.emp,Double::sum);
        });
        return damage.entrySet().stream().sorted(Map.Entry.<String,Double>comparingByValue().reversed()).limit(5)
                .map(e->new EmpWeapon(e.getKey(),e.getValue(),100*e.getValue()/fleet.emp,
                        fleet.empByWeapon.get(Reports.cell(e.getKey().replace('"','\''))))).toList();
    }
}
