package blackbox.dcr;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import data.scripts.combatanalytics.IntelCombatReport;
import data.scripts.combatanalytics.data.CombatResult;
import java.util.ArrayDeque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Session-only Intel entries. DCR still renders and exports the individual fights. */
public final class BlackBoxIntel extends IntelCombatReport {
    private static final String TAG = "Black Box";
    private static final int LIMIT = 20;
    private static final ArrayDeque<BlackBoxIntel> recent = new ArrayDeque<>();
    private static BlackBoxIntel selected;

    private final transient List<CombatResult> results;
    private final String opponent, run, sortKey;
    private final boolean won;

    private BlackBoxIntel(FactionAPI faction, CombatResult combat, String label, int number, int count, boolean won) {
        super(faction, combat);
        results = List.of(combat);
        opponent = label;
        this.won = won;
        int seconds = Math.round(combat.combatDurationSeconds);
        run = String.format(Locale.ROOT, "Run %02d/%02d    %%s    %d:%02d", number, count, seconds / 60, seconds % 60);
        // Campaign time stands still through a batch. Sort by when each fight ended.
        sortKey = TAG + " " + (Long.MAX_VALUE - combat.engagementEndTime);
        setNew(false);
    }

    // DCR asks for the fight from inside super(), before we can give it the result.
    List<CombatResult> results() { return results == null ? List.of() : results; }
    @Override public boolean shouldRemoveIntel() { return results == null; }
    @Override public String getSortString() { return sortKey; }
    @Override public Set<String> getIntelTags(SectorMapAPI map) { return new LinkedHashSet<>(List.of(TAG)); }

    @Override public void createIntelInfo(TooltipMakerAPI info, ListInfoMode mode) {
        info.addPara(opponent, 0f);
        info.addPara(run, 2f, won ? Misc.getPositiveHighlightColor() : Misc.getNegativeHighlightColor(),
                won ? "Victory" : "Defeat");
    }

    public static void publish(FactionAPI faction, CombatResult combat, String label, int number, int count, boolean won) {
        var sector = Global.getSector();
        var manager = sector.getIntelManager();
        if (manager == null) return;
        var entry = new BlackBoxIntel(faction, combat, label, number, count, won);
        if (!entry.isValid()) throw new IllegalStateException("DCR could not read fight " + combat.combatId);
        manager.addIntel(entry, true);
        recent.addLast(entry);
        if (recent.size() > LIMIT) {
            var oldest = recent.removeFirst();
            if (sector.getIntel().getSelectedIntel() == oldest) sector.getIntel().setSelectedIntel(null);
            manager.removeIntel(oldest);
        }
    }

    public static void reset() {
        recent.clear();
        selected = null;
    }

    public static void beforeSave() {
        if (recent.isEmpty()) return;
        var sector = Global.getSector();
        // Intel remembers the selection even after we remove the entry from the list.
        if (sector.getIntel().getSelectedIntel() instanceof BlackBoxIntel entry) {
            selected = entry;
            sector.getIntel().setSelectedIntel(null);
        }
        for (var entry : recent) sector.getIntelManager().removeIntel(entry);
    }

    public static void afterSave() {
        if (recent.isEmpty()) return;
        var sector = Global.getSector();
        for (var entry : recent) {
            Long timestamp = entry.getPlayerVisibleTimestamp();
            sector.getIntelManager().addIntel(entry, true);
            entry.setPlayerVisibleTimestamp(timestamp);
        }
        if (selected != null) {
            sector.getIntel().setSelectedIntel(selected);
            selected = null;
        }
    }
}
