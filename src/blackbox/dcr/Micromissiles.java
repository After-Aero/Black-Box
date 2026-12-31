package blackbox.dcr;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.*;
import data.scripts.combatanalytics.damagedetection.DamageDetectorResult;
import java.util.*;
import static blackbox.dcr.ReportRows.clean;

// Count launches only while DCR records the fight.
public final class Micromissiles {
    private Micromissiles() {}

    private static final String PROJECTILE = "diableavionics_micromissile";
    private static final String THRUSH = "Thrush splits";
    private static Battle active;

    public static void launch(MissileAPI missile, ShipAPI ship) {
        if (active != null && missile != null && PROJECTILE.equals(missile.getProjectileSpecId()))
            active.pending.put(missile, ship);
    }

    static void begin(CombatEngineAPI engine) {
        active = engine == null || engine.isMission() || Global.getSettings().getMissileSpec(PROJECTILE) == null
                ? null : new Battle(engine);
    }

    static void advance() {
        if (active == null) return;
        try {
            active.sample();
        } catch (RuntimeException e) {
            active = null;
            Global.getLogger(Micromissiles.class).warn("Skipping micromissile data for this combat", e);
        }
    }

    static String finish(DamageDetectorResult result) {
        Battle battle = active;
        active = null;
        if (battle == null || result == null || result.combatId == null) return "";
        try {
            battle.flush();
            if (!battle.rows.isEmpty() && result.combatDurationSeconds > 0) {
                return battle.tsv(result.combatId, result.combatDurationSeconds);
            }
        } catch (RuntimeException e) {
            Global.getLogger(Micromissiles.class).warn("Could not finish micromissile counts", e);
        }
        return "";
    }

    private record Key(String side, String scope, String hull, String id, String name, String group) {}
    private static final class Stat {
        int launches, peak, now, scanOnly;
        double seconds;
        void sample(double dt) {
            peak = Math.max(peak, now);
            seconds += now * dt;
            now = 0;
        }
    }

    private static final class Battle {
        private final CombatEngineAPI engine;
        private final IdentityHashMap<MissileAPI,ShipAPI> pending = new IdentityHashMap<>();
        private final IdentityHashMap<MissileAPI,Stat[]> known = new IdentityHashMap<>();
        private final IdentityHashMap<ShipAPI,Map<String,Stat[]>> sources = new IdentityHashMap<>();
        private final Map<Key,Stat> rows = new LinkedHashMap<>();
        private final List<Stat> airborne = new ArrayList<>();
        private final Set<String> withThrush = new HashSet<>();
        private final Map<String,Double> deployed = new HashMap<>();
        private final Set<ShipAPI> listed = Collections.newSetFromMap(new IdentityHashMap<>());
        private double elapsed, nextCleanup = 10;

        Battle(CombatEngineAPI engine) { this.engine = engine; }

        static String classify(String w) {
            if (w == null) return null;
            return switch (w) {
                case PROJECTILE, "diableavionics_microbuiltin" -> "Small launchers";
                case "diableavionics_microcluster", "diableavionics_microcluster2",
                     "diableavionics_microcluster_left", "diableavionics_microcluster_left2" -> "Built-in Cluster";
                case "diableavionics_microarray", "diableavionics_microarrayM" -> "Built-in Array";
                case "diableavionics_itanolauncher" -> "Micro Swarmer";
                case "diableavionics_thrush" -> THRUSH;
                default -> null;
            };
        }

        private Stat row(Key key) { return rows.computeIfAbsent(key, k -> new Stat()); }

        private static String id(ShipAPI ship) {
            if (ship.isFighter()) return ship.getId();
            var member = ship.getFleetMember();
            return member == null ? ship.getId() : member.getId();
        }

        private Stat[] series(ShipAPI ship, String group) {
            Map<String,Stat[]> byWeapon = sources.computeIfAbsent(ship, x -> new HashMap<>());
            Stat[] cached = byWeapon.get(group);
            if (cached != null) return cached;
            String hull = ship.getHullSpec() == null ? "unknown" : ship.getHullSpec().getHullId();
            String side = ship.getOriginalOwner() == 0 ? "Player" : ship.getOriginalOwner() == 1 ? "Enemy" : "Other";
            var member = ship.isFighter() ? null : ship.getFleetMember();
            String name = member == null ? "" : member.getShipName();
            Stat detail = row(new Key(side, "Ship", hull, id(ship), name, group));
            Stat summary = row(new Key(side, "Hull", hull, "", "", group));
            Stat[] result;
            if (group.equals("Other") || group.equals("Unattributed")) {
                result = new Stat[] {detail, summary};
            } else {
                // A Thrush can join halfway through the fight. Keep the joint peak from the first frame.
                Stat all = row(new Key(side, "Saturation", "All", "", "", "Direct + Thrush"));
                if (group.equals(THRUSH)) {
                    withThrush.add(side);
                    result = new Stat[] {detail, summary, all};
                } else {
                    Stat direct = row(new Key(side, "Fleet", "All", "", "", "Direct launchers"));
                    result = new Stat[] {detail, summary, direct, all};
                }
            }
            byWeapon.put(group, result);
            return result;
        }

        private Stat[] observe(MissileAPI missile, ShipAPI ship, boolean scan) {
            Stat[] stats = known.get(missile);
            if (stats != null) return stats;
            if (ship == null) ship = missile.getSource();
            WeaponAPI weapon = missile.getWeapon();
            if (ship == null && weapon != null) ship = weapon.getShip();
            String group = weapon == null ? "Unattributed" : Objects.requireNonNullElse(classify(weapon.getId()), "Other");
            stats = ship == null ? new Stat[]{row(new Key("Other","Ship","unknown","","","Unattributed"))}
                    : series(ship, group);
            known.put(missile, stats);
            for (Stat s : stats) { s.launches++; if (scan) s.scanOnly++; }
            return stats;
        }

        // Thrush sets the parent weapon after the submunition spawns.
        void flush() {
            if (pending.isEmpty()) return;
            for (Map.Entry<MissileAPI,ShipAPI> e : pending.entrySet()) observe(e.getKey(),e.getValue(),false);
            pending.clear();
        }

        void sample() {
            if (engine.isPaused()) return;
            double now = engine.getTotalElapsedTime(false);
            double dt = now - elapsed;
            if (dt <= 0) return;
            elapsed = now;
            var ships = engine.getShips();
            for (ShipAPI ship : ships) {
                if (!ship.isAlive()) continue;
                // Include launchers that never get a shot off.
                if (listed.add(ship)) {
                    for (WeaponAPI w : ship.getAllWeapons()) {
                        String group = classify(w.getId());
                        if (group != null) series(ship, group);
                    }
                }
                if (sources.containsKey(ship)) deployed.merge(id(ship), dt, Double::sum);
            }
            var missiles = engine.getMissiles();
            // Release spent missiles and replaced fighters. The counters keep no combat objects.
            if (now >= nextCleanup) {
                Set<ShipAPI> present = Collections.newSetFromMap(new IdentityHashMap<>());
                present.addAll(ships);
                listed.retainAll(present);
                sources.keySet().retainAll(present);
                if (!known.isEmpty()) {
                    Set<MissileAPI> live = Collections.newSetFromMap(new IdentityHashMap<>());
                    live.addAll(missiles);
                    known.keySet().retainAll(live);
                }
                nextCleanup = now + 10;
            }
            flush();
            for (MissileAPI m : missiles) {
                if (!PROJECTILE.equals(m.getProjectileSpecId())) continue;
                Stat[] stats = observe(m, null, true);
                if (!m.isFizzling() && !m.didDamage() && m.getHitpoints() > 0) {
                    for (Stat s : stats) if (s.now++ == 0) airborne.add(s);
                }
            }
            // Retired fighters keep their rows for export, without a per-frame cost.
            for (Stat s : airborne) s.sample(dt);
            airborne.clear();
        }

        static double fmt(double v) { return Math.round(v * 1000) / 1000.0; }

        String tsv(String combatId, double duration) {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<Key,Stat> line : rows.entrySet()) {
                Stat s = line.getValue();
                Key k = line.getKey();
                if (k.scope.equals("Saturation") && !withThrush.contains(k.side)) continue;
                double time = k.scope.equals("Ship") ? deployed.getOrDefault(k.id, 0.0) : 0;
                sb.append(combatId).append('\t').append(k.side).append('\t').append(k.scope).append('\t')
                  .append(clean(k.hull)).append('\t').append(clean(k.id)).append('\t').append(clean(k.name))
                  .append('\t').append(k.group).append('\t').append(s.launches).append('\t')
                  .append(fmt(60*s.launches/duration)).append('\t').append(fmt(s.seconds/duration))
                  .append('\t').append(s.peak).append('\t').append(fmt(s.seconds)).append('\t')
                  .append(fmt(duration)).append('\t').append(time > 0 ? String.valueOf(fmt(time)) : "")
                  .append('\t').append(time > 0 ? String.valueOf(fmt(60*s.launches/time)) : "")
                  .append('\t').append(s.scanOnly).append("\r\n");
            }
            return sb.toString();
        }
    }
}
