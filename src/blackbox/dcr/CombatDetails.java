package blackbox.dcr;

import data.scripts.combatanalytics.BlackBoxResult;
import data.scripts.combatanalytics.data.CombatResult;

/** DamageDetector finishes before either DCR or Black Box builds the result. */
public record CombatDetails(String missiles, String emp) {
    static final CombatDetails EMPTY = new CombatDetails("", "");
    private static String pendingId;
    private static CombatDetails pending;

    static void capture(String id, String missiles, String emp) {
        pendingId = id;
        pending = new CombatDetails(missiles, emp);
    }

    static void reset() {
        pendingId = null;
        pending = null;
    }

    static CombatDetails take(String id) {
        if (id == null || !id.equals(pendingId)) return null;
        var details = pending;
        reset();
        return details;
    }

    public static CombatDetails simulation(String id) {
        var details = take(id);
        return details == null ? EMPTY : details;
    }

    public static CombatDetails of(CombatResult result) {
        if (result instanceof BlackBoxResult fight) return fight.details;
        return CampaignReports.load(result.combatId);
    }
}
