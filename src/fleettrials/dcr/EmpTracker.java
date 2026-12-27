package fleettrials.dcr;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.combat.ShipEngineControllerAPI.ShipEngineAPI;
import data.scripts.combatanalytics.damagedetection.DamageDetectorResult;
import data.scripts.combatanalytics.damagedetection.DamageRecord;
import data.scripts.combatanalytics.damagedetection.DamageSourceKind;
import org.lwjgl.util.vector.Vector2f;
import java.util.*;
import static fleettrials.dcr.ReportRows.clean;

/** Observe applied damage only. A spawned arc can miss or deal no EMP. */
final class EmpTracker {
    static final ReportRows ROWS = new ReportRows("DCR_EMP_", "EMP damage by target",
            "Combat ID\tFiring Ship ID\tFiring Ship\tFiring Side\tWeapon\tTarget Ship ID\tTarget Ship"
            + "\tTarget Side\tTarget Hull Size\tSource\tContact\tEMP hits\tEMP Damage"
            + "\tWeapon disables (EMP only)\tEngine disables (EMP only)"
            + "\tWeapon disables (mixed)\tEngine disables (mixed)\r\n");
    private static Battle active;

    static void begin(CombatEngineAPI engine) {
        active = engine == null || engine.isMission() ? null : new Battle(engine);
    }

    static void spawned(Object arc, Object point, Object anchor, Object target) {
        if (active == null || !(arc instanceof EmpArcEntityAPI entity)
                || !(point instanceof Vector2f from) || !(target instanceof ShipAPI ship)
                || anchor != ship) return;
        try {
            // Nocturne uses this exact test on the beam contact for both branches.
            ShieldAPI shield = ship.getShield();
            boolean covered = shield != null && shield.isWithinArc(from);
            active.origins.put(entity, new Origin(ship, covered));
        } catch (RuntimeException | LinkageError e) { fail(e); }
    }

    static void enter(Object ship, Object param) {
        if (active == null) return;
        try {
            active.enter(ship instanceof ShipAPI s ? s : null, param);
        } catch (RuntimeException | LinkageError e) { fail(e); }
    }

    static void leave() {
        if (active != null && active.depth > 0) active.frames.get(--active.depth).clear();
    }

    static void record(DamageRecord hit) {
        if (active == null || hit.target == null || !(hit.empDamage > 0)) return;
        try {
            active.record(hit);
        } catch (RuntimeException | LinkageError e) { fail(e); }
    }

    static void advance() {
        if (active == null || active.pending.isEmpty()) return;
        try {
            active.confirm();
        } catch (RuntimeException | LinkageError e) { fail(e); }
    }

    static void finish(DamageDetectorResult result) {
        Battle battle = active;
        active = null;
        if (battle == null || result == null || result.combatId == null || battle.rows.isEmpty()) return;
        try {
            battle.confirm();
            ROWS.store(result.combatId, battle.tsv(result.combatId));
        } catch (RuntimeException | LinkageError e) { fail(e); }
    }

    private static void fail(Throwable error) {
        active = null;
        Global.getLogger(EmpTracker.class).warn("Skipping EMP breakdown for this combat", error);
    }

    private record Origin(ShipAPI target, boolean shield) {}
    private record Actor(String id, String name, String side, String size) {
        static Actor of(ShipAPI ship) {
            if (ship == null) return new Actor("", "Unknown", "Other", "");
            int owner = ship.getOriginalOwner();
            String side = owner == 0 ? "Player" : owner == 1 ? "Enemy" : "Other";
            if (ship.isFighter()) return new Actor("", "Fighters", side, "FIGHTER");
            var member = ship.getFleetMember();
            return new Actor(clean(member == null ? ship.getId() : member.getId()),
                    clean(member == null ? ship.getName() : member.getShipName()),
                    side, ship.getHullSize().name());
        }
    }

    private record Key(Actor source, String weapon, Actor target, DamageSourceKind kind, String contact) {}
    private static final class Counts {
        double emp;
        int hits, weapons, engines, mixedWeapons, mixedEngines;

        void disabled(Object part, boolean mixed) {
            if (part instanceof WeaponAPI) {
                if (mixed) mixedWeapons++; else weapons++;
            } else {
                if (mixed) mixedEngines++; else engines++;
            }
        }
    }

    // Only keep components that were working immediately before this hit.
    private static final class Frame {
        ShipAPI target;
        Origin origin;
        final ArrayList<Object> working = new ArrayList<>();

        void clear() {
            target = null;
            origin = null;
            working.clear();
        }

        void watch(ShipAPI ship) {
            for (WeaponAPI w : ship.getAllWeapons()) {
                if (!w.isDecorative() && w.getCurrHealth() > 0 && !w.isDisabled()
                        && !w.isPermanentlyDisabled() && !w.isForceDisabled()) working.add(w);
            }
            var controller = ship.getEngineController();
            if (controller != null) {
                for (ShipEngineAPI e : controller.getShipEngines()) {
                    if (e.getHitpoints() > 0 && !e.isDisabled() && !e.isPermanentlyDisabled()) working.add(e);
                }
            }
        }
    }

    private static boolean disabled(Object part) {
        return part instanceof WeaponAPI w ? w.isDisabled() : ((ShipEngineAPI) part).isDisabled();
    }

    private static float health(Object part) {
        return part instanceof WeaponAPI w ? w.getCurrHealth() : ((ShipEngineAPI) part).getHitpoints();
    }

    private record Pending(ShipAPI ship, Object part, Counts counts, boolean mixed, float expires) {}

    private static final class Battle {
        final CombatEngineAPI engine;
        final Map<EmpArcEntityAPI,Origin> origins = new WeakHashMap<>();
        final Map<Key,Counts> rows = new LinkedHashMap<>();
        final ArrayList<Frame> frames = new ArrayList<>();
        final ArrayList<Pending> pending = new ArrayList<>();
        int depth;

        Battle(CombatEngineAPI engine) { this.engine = engine; }

        void enter(ShipAPI ship, Object param) {
            if (depth == frames.size()) frames.add(new Frame());
            Frame f = frames.get(depth++);
            if (ship == null) return;
            f.target = ship;
            // Another hit on the same ship makes an outer before/after comparison ambiguous.
            for (int i = 0; i < depth - 1; i++) {
                Frame outer = frames.get(i);
                if (outer.target == ship) outer.working.clear();
            }
            if (param instanceof EmpArcEntityAPI arc) {
                f.origin = origins.get(arc);
            } else if (param instanceof BeamAPI beam) {
                if (beam.getDamage() == null || beam.getDamage().getFluxComponent() <= 0) return;
            } else if (!(param instanceof DamagingProjectileAPI shot && shot.getEmpAmount() > 0)) {
                return;
            }
            if (ship.isAlive() && !ship.isHulk()) f.watch(ship);
        }

        String contact(DamageRecord r, Frame f) {
            if (r.kind == DamageSourceKind.EMP_ARC) {
                if (f == null || f.origin == null || f.origin.target != f.target) return "Unknown";
                return f.origin.shield ? "Through shield" : "Exposed";
            }
            if (r.shieldDamage > 0) return "Shield";
            if (r.armorDamage > 0 && r.hullDamage > 0) return "Armor + hull";
            if (r.armorDamage > 0) return "Armor";
            return r.hullDamage > 0 ? "Hull" : "Unknown";
        }

        void record(DamageRecord r) {
            Frame f = depth == 0 ? null : frames.get(depth - 1);
            if (f != null && (f.target == null || (f.target != r.target
                    && f.target.getParentStation() != r.target))) f = null;
            Key key = new Key(Actor.of(r.source), clean(r.weaponName), Actor.of(r.target), r.kind, contact(r, f));
            Counts c = rows.computeIfAbsent(key, k -> new Counts());
            c.hits++;
            c.emp += r.empDamage;
            if (f == null || f.working.isEmpty() || r.wasKillingBlow || !f.target.isAlive()
                    || f.target.isHulk()) return;
            boolean mixed = r.armorDamage > 0 || r.hullDamage > 0 || r.shieldDamage > 0;
            for (Object part : f.working) {
                // In RC10 component HP hits zero first. Disabled state can follow on the next update.
                if (health(part) > 0) continue;
                if (disabled(part)) c.disabled(part, mixed);
                else pending.add(new Pending(f.target, part, c, mixed, engine.getTotalElapsedTime(false) + 0.5f));
            }
        }

        void confirm() {
            float now = engine.getTotalElapsedTime(false);
            for (int i = pending.size() - 1; i >= 0; i--) {
                Pending p = pending.get(i);
                if (p.ship.isAlive() && !p.ship.isHulk() && now <= p.expires) {
                    if (disabled(p.part)) p.counts.disabled(p.part, p.mixed);
                    else if (health(p.part) <= 0) continue;
                }
                pending.remove(i);
            }
        }

        String tsv(String id) {
            StringBuilder sb = new StringBuilder();
            rows.forEach((k,c) -> {
                Actor s = k.source, t = k.target;
                String targetId = t.size.equals("FIGHTER") ? id + "_dcr_damage_by_target_fighters_"
                        + (t.side.equals("Player") ? "0" : t.side.equals("Enemy") ? "1" : "other") : t.id;
                sb.append(id).append('\t').append(s.id).append('\t').append(s.name).append('\t')
                        .append(s.side).append('\t').append(k.weapon).append('\t').append(targetId).append('\t')
                        .append(t.name).append('\t').append(t.side).append('\t').append(t.size).append('\t')
                        .append(k.kind).append('\t').append(k.contact).append('\t').append(c.hits).append('\t')
                        .append(Math.round(c.emp * 1000) / 1000.0).append('\t').append(c.weapons).append('\t')
                        .append(c.engines).append('\t').append(c.mixedWeapons).append('\t').append(c.mixedEngines)
                        .append("\r\n");
            });
            return sb.toString();
        }
    }
}
