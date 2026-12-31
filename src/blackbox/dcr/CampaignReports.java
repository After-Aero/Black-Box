package blackbox.dcr;

import com.fs.starfarer.api.Global;
import data.scripts.combatanalytics.SerializationManager;
import data.scripts.combatanalytics.data.CombatResult;
import data.scripts.combatanalytics.util.CompressionUtil;
import patchlib.api.context.AfterContext;
import patchlib.api.context.BeforeContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.After;
import patchlib.api.patch.Before;
import patchlib.api.patch.Patch;

import java.util.*;

/** Keep only strings in the campaign save, so removing Black Box leaves DCR's history readable. */
@Patch(target = @ClassMatch(type = SerializationManager.class))
public final class CampaignReports {
    static final String KEY = "aero_black_box_dcr_v1";
    private static final Map<String, CombatDetails> recent = new LinkedHashMap<>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, CombatDetails> eldest) {
            return size() > 64;
        }
    };

    private CampaignReports() {}

    public static void onLoad() {
        recent.clear();
        CombatDetails.reset();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> saved(boolean create) {
        var sector = Global.getSector();
        if (sector == null) return null;
        var data = sector.getPersistentData();
        if (create) data.computeIfAbsent(KEY, key -> new HashMap<String, String>());
        return (Map<String, String>) data.get(KEY);
    }

    @Before(target = @MethodMatch(methodName = "saveCombatResult", parameterTypes = {CombatResult.class}))
    public static void rememberId(BeforeContext context) {
        // DCR can replace a duplicate combat ID before it saves the new result.
        context.setLocal(KEY, ((CombatResult) context.getArg(0)).combatId);
    }

    @After(target = @MethodMatch(methodName = "saveCombatResult", parameterTypes = {CombatResult.class}))
    public static void save(AfterContext context) {
        String original = context.getLocal(KEY);
        var details = CombatDetails.take(original);
        if (details == null) return;
        var result = (CombatResult) context.getArg(0);
        try {
            // DCR catches its own write errors. Only keep records it accepted.
            if (!SerializationManager.getAllSavedCombatResults().contains(result)) return;
            String id = result.combatId;
            if (!original.equals(id)) {
                details = new CombatDetails(rekey(details.missiles(), id), rekey(details.emp(), id));
            }
            recent.put(id, details);
            saved(true).put(id, pack(details));
        } catch (Exception | LinkageError error) {
            Global.getLogger(CampaignReports.class).warn("Could not save extra DCR stats for " + result.combatId, error);
        }
    }

    private static String rekey(String rows, String id) {
        return rows.replaceAll("(?m)^[^\\t\\r\\n]+\\t", id + "\t");
    }

    // DCR briefly clears its whole history while trimming old battles. Wait for the replacement list.
    @After(target = @MethodMatch(methodName = "saveCombatResults", parameterTypes = {List.class}))
    public static void afterTrim(AfterContext context) {
        prune();
    }

    public static void prune() {
        try {
            var records = saved(false);
            if (records == null || SerializationManager.dataIsCorrupt) return;
            var results = SerializationManager.getAllSavedCombatResults();
            if (SerializationManager.dataIsCorrupt) return;
            var retained = new HashSet<String>();
            for (var result : results) retained.add(result.combatId);
            records.keySet().retainAll(retained);
            recent.keySet().retainAll(retained);
            if (records.isEmpty()) Global.getSector().getPersistentData().remove(KEY);
        } catch (RuntimeException | LinkageError error) {
            Global.getLogger(CampaignReports.class).warn("Could not trim extra DCR stats", error);
        }
    }

    static CombatDetails load(String id) {
        if (id == null) return CombatDetails.EMPTY;
        var cached = recent.get(id);
        if (cached != null) return cached;
        try {
            var records = saved(false);
            var text = records == null ? null : records.get(id);
            if (text != null) {
                var details = unpack(text);
                recent.put(id, details);
                return details;
            }
        } catch (Exception | LinkageError error) {
            Global.getLogger(CampaignReports.class).warn("Could not read extra DCR stats for " + id, error);
        }
        var legacy = new CombatDetails(MissileReports.ROWS.legacy(id), EmpTracker.ROWS.legacy(id));
        recent.put(id, legacy);
        return legacy;
    }

    private static String pack(CombatDetails details) {
        if (details.equals(CombatDetails.EMPTY)) return "";
        String text = details.missiles().length() + "\n" + details.missiles() + details.emp();
        return Base64.getEncoder().encodeToString(CompressionUtil.compress(text));
    }

    private static CombatDetails unpack(String text) {
        if (text.isEmpty()) return CombatDetails.EMPTY;
        String rows = CompressionUtil.decompress(Base64.getDecoder().decode(text));
        int start = rows.indexOf('\n') + 1;
        int split = start + Integer.parseInt(rows.substring(0, start - 1));
        return new CombatDetails(rows.substring(start, split), rows.substring(split));
    }
}
