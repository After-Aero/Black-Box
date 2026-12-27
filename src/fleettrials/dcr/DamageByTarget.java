package fleettrials.dcr;

import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import data.scripts.combatanalytics.data.Ship;
import data.scripts.combatanalytics.data.ShipStatus;
import data.scripts.combatanalytics.data.WeaponShipDamage;
import data.scripts.combatanalytics.function.GroupedByShipDamage;
import java.util.List;

record DamageByTarget(double ships, double fighters) {
    private static final String FIGHTER_TOTAL_ID = "dcr_damage_by_target_fighters";
    static final DamageByTarget ZERO = new DamageByTarget(0, 0);

    static Ship fighterTarget(String combatId, int owner) {
        return new Ship(combatId + "_" + FIGHTER_TOTAL_ID + "_" + owner, "Fighters", HullSize.FIGHTER, "Fighters",
                0, 0, owner, 0, "", FIGHTER_TOTAL_ID, ShipStatus.OK, "", 0);
    }

    static DamageByTarget from(Iterable<WeaponShipDamage> damage) {
        double ships = 0;
        double fighters = 0;
        for (WeaponShipDamage row : damage) {
            double amount = row.shieldDamage + row.armorDamage + row.hullDamage;
            switch (row.target.hullSize) {
                case FIGHTER -> fighters += amount;
                case FRIGATE, DESTROYER, CRUISER, CAPITAL_SHIP -> ships += amount;
                case DEFAULT -> { }
            }
        }
        return new DamageByTarget(ships, fighters);
    }

    static DamageByTarget fleetTotal(List<GroupedByShipDamage> fleet) {
        DamageByTarget total = ZERO;
        for (GroupedByShipDamage ship : fleet) total = total.plus(from(ship.allDamages));
        return total;
    }

    DamageByTarget plus(DamageByTarget other) {
        return new DamageByTarget(ships + other.ships, fighters + other.fighters);
    }
}
