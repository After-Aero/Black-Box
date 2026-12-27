package fleettrials.dcr;

import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import data.scripts.combatanalytics.data.CombatResult;
import data.scripts.combatanalytics.data.Ship;
import data.scripts.combatanalytics.data.WeaponShipDamage;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import patchlib.api.context.AfterContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.After;
import patchlib.api.patch.Patch;

@Patch(target = @ClassMatch(type = CombatResult.class))
public final class CombatResultPatch {
    @After(target = @MethodMatch(methodName = "setWeaponDamages", parameterTypes = {WeaponShipDamage[].class}))
    public static void retainFighterDamage(AfterContext context) {
        CombatResult result = context.getInferredSelf();
        WeaponShipDamage[] damage = (WeaponShipDamage[]) context.getArg(0);
        Map<FighterKey, WeaponShipDamage> fighters = new LinkedHashMap<>();
        Map<Integer, Ship> fighterTargets = new HashMap<>();
        for (WeaponShipDamage row : damage) {
            if (row.target.hullSize == HullSize.FIGHTER && row.source.owner != row.target.owner
                    && !row.isHealing() && row.shieldDamage + row.armorDamage + row.hullDamage > 0) {
                Ship target = fighterTargets.computeIfAbsent(row.target.owner,
                        owner -> DamageByTarget.fighterTarget(result.combatId, owner));
                FighterKey key = new FighterKey(row.source, row.weapon, target.owner);
                WeaponShipDamage total = fighters.computeIfAbsent(key,
                        ignored -> new WeaponShipDamage(row.source, target, row.weapon));
                total.shieldDamage += row.shieldDamage;
                total.armorDamage += row.armorDamage;
                total.hullDamage += row.hullDamage;
                total.empDamage += row.empDamage;
                total.hits += row.hits;
            }
        }

        if (fighters.isEmpty()) return;

        int next = result.weaponShipDamages.length;
        WeaponShipDamage[] recorded = Arrays.copyOf(result.weaponShipDamages, next + fighters.size());
        for (WeaponShipDamage row : fighters.values()) recorded[next++] = row;
        result.weaponShipDamages = recorded;
    }

    private record FighterKey(Ship source, String weapon, int owner) { }
}
