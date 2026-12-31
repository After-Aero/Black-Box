package blackbox.dcr;

import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import data.scripts.combatanalytics.IntelCombatReport;
import data.scripts.combatanalytics.data.CombatResult;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Session-only Intel entries. DCR still renders and exports the individual fights. */
public final class BlackBoxIntel extends IntelCombatReport {
    private static final String TAG = "Black Box";
    private final transient List<CombatResult> results;
    private final String player, opponent, run, sortKey;
    private final boolean won;

    public BlackBoxIntel(FactionAPI faction, CombatResult combat, String player, String label, int number, int count, boolean won) {
        super(faction, combat);
        results = List.of(combat);
        this.player = player;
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
    @Override public boolean isHidden() { return hidden != null; }
    @Override public String getSortString() { return sortKey; }
    @Override public Set<String> getIntelTags(SectorMapAPI map) { return new LinkedHashSet<>(List.of(TAG)); }

    @Override public void createIntelInfo(TooltipMakerAPI info, ListInfoMode mode) {
        info.addPara(opponent, 0f);
        info.addPara("Your side     " + player, 2f);
        info.addPara(run, 2f, won ? Misc.getPositiveHighlightColor() : Misc.getNegativeHighlightColor(),
                won ? "Victory" : "Defeat");
    }
}
