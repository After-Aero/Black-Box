package blackbox.dcr;

import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import data.scripts.combatanalytics.IntelCombatReport;
import data.scripts.combatanalytics.TextTable;
import data.scripts.combatanalytics.function.AggregateDamage;
import data.scripts.combatanalytics.function.DamageSet;
import data.scripts.combatanalytics.function.GroupedByShipDamage;
import data.scripts.combatanalytics.util.Helpers;
import java.util.ArrayList;
import java.util.List;
import patchlib.api.context.AfterContext;
import patchlib.api.context.BeforeContext;
import patchlib.api.context.ConstructorCallContext;
import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.After;
import patchlib.api.patch.Before;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectConstructorCall;
import patchlib.api.patch.RedirectMethodCall;
import patchlib.api.query.FieldQuery;
import patchlib.api.spec.FieldQuerySpec;

@Patch(target = @ClassMatch(type = IntelCombatReport.class))
public final class ReportPatch {
    private static final FieldQuerySpec PLAYER_STATS = FieldQuery.create().fieldName("AllPlayerShipStats").build();
    private static final FieldQuerySpec ENEMY_STATS = FieldQuery.create().fieldName("EnemyShipStats").build();

    @Before(target = @MethodMatch(methodName = "getDataIfExists", parameterCount = 0))
    public static void readSimulation(BeforeContext context) {
        if (context.getInferredSelf() instanceof BlackBoxIntel entry) context.skipOriginal(entry.results());
    }

    @After(target = @MethodMatch(methodName = "computeSummaryHeight", parameterCount = 1))
    public static void reserveSummarySpace(AfterContext context) {
        IntelCombatReport report = context.getInferredSelf();
        int lines = 2 + MissileReports.summary(report).lines();
        context.setReturnValue((Integer) context.getReturnValue() + lines * 21);
    }

    @After(target = @MethodMatch(methodName = "buildSummaryStatsTable", parameterCount = 3))
    public static void addFleetTotals(AfterContext context) {
        TooltipMakerAPI surface = (TooltipMakerAPI) context.getArg(0);
        Object report = context.getArg(2);
        List<GroupedByShipDamage> player = context.<List<GroupedByShipDamage>>getField(PLAYER_STATS, report).get();
        List<GroupedByShipDamage> enemy = context.<List<GroupedByShipDamage>>getField(ENEMY_STATS, report).get();
        addFleetLine(surface, "Player damage", DamageByTarget.fleetTotal(player));
        addFleetLine(surface, "Enemy damage", DamageByTarget.fleetTotal(enemy));
        IntelCombatReport intel = context.getInferredSelf();
        MissileReports.Summary micros = MissileReports.summary(intel);
        addMicros(surface, "Player", micros.player());
        addMicros(surface, "Enemy", micros.enemy());
    }

    private static void addMicros(TooltipMakerAPI surface, String side, MissileStats total) {
        if (total.coveredFights == 0) return;
        var values = new ArrayList<String>();
        String label = side + " micros";
        if (total.directFights > 0) {
            label += "    %s direct    %s/min";
            values.add(format(total.direct));
            values.add(format(total.launchesPerMinute()));
        }
        if (total.thrushFights > 0) {
            label += "    %s Thrush splits";
            values.add(format(total.splits));
        }
        values.add(String.format(java.util.Locale.ROOT, "%.1f", total.meanAirborne()));
        values.add(format(total.peak));
        surface.addPara(label + "    %s avg airborne    %s peak", 3f,
                Misc.getTextColor(), Misc.getHighlightColor(), values.toArray(String[]::new));
    }

    private static void addFleetLine(TooltipMakerAPI surface, String label, DamageByTarget total) {
        surface.addPara(label + "    Ships %s    Fighters %s", 3f,
                Misc.getTextColor(), Misc.getHighlightColor(), format(total.ships()), format(total.fighters()));
    }

    // DCR uses kills to decide which weapons to show here. Keep fighter hits visible even at zero kills.
    @RedirectMethodCall(target = @MethodMatch(methodName = "getTransientData", parameterCount = 0),
            owner = @ClassMatch(type = AggregateDamage.class), call = @MethodMatch(methodName = "getFighterKills"))
    public static void showWeaponWithFighterDamage(MethodCallContext context) {
        int kills = (Integer) context.call();
        AggregateDamage damage = context.getInferredCallReceiver();
        context.setResult(kills == 0 && damage.totalRealDamage() > 0 ? 1 : kills);
    }

    @RedirectConstructorCall(target = @MethodMatch(methodName = "buildWeaponStatsTable", parameterCount = 5),
            type = @ClassMatch(type = TextTable.class))
    public static void addWeaponColumns(ConstructorCallContext context) {
        Object[] originalColumns = (Object[]) context.getCallArg(2);
        if (originalColumns.length != 20) {
            context.setResult(context.call());
            return;
        }

        @SuppressWarnings("unchecked")
        List<DamageSet> weapons = (List<DamageSet>) context.getArg(2);
        float width = (Float) context.getArg(4);
        context.setResult(new DamageTable((FactionAPI) context.getCallArg(0), (Float) context.getCallArg(1),
                originalColumns, width, weapons));
    }

    private static String format(double damage) {
        return Helpers.INT_FORMAT.format(damage);
    }

    private static final class DamageTable extends TextTable {
        private static final float[] COLUMN_WIDTHS = {0.25f, 0.10f, 0.10f, 0.08f, 0.072f, 0.08f,
                0.074f, 0.06f, 0.056f, 0.064f, 0.064f};
        private final List<DamageByTarget> weaponTotals;
        private final DamageByTarget total;
        private int nextRow;

        DamageTable(FactionAPI faction, float rowHeight, Object[] originalColumns, float width, List<DamageSet> weapons) {
            super(faction, rowHeight, columns(originalColumns, width));
            weaponTotals = new ArrayList<>(weapons.size());
            DamageByTarget combined = DamageByTarget.ZERO;
            for (DamageSet weapon : weapons) {
                DamageByTarget weaponTotal = DamageByTarget.from(weapon);
                weaponTotals.add(weaponTotal);
                combined = combined.plus(weaponTotal);
            }
            total = combined;
        }

        @Override
        public void addRow(Object... cells) {
            int row = nextRow++;
            DamageByTarget damage = row == 0 ? total : row <= weaponTotals.size() ? weaponTotals.get(row - 1) : null;
            Object[] result = new Object[cells.length + 3];
            System.arraycopy(cells, 0, result, 0, 6);
            result[6] = Alignment.RMID;
            result[7] = cells[4];
            result[8] = damage == null ? "" : format(damage.fighters());
            System.arraycopy(cells, 6, result, 9, cells.length - 6);
            super.addRow(result);
        }

        private static Object[] columns(Object[] original, float width) {
            Object[] columns = {
                    original[0], 0f, "Ship dmg", 0f, "Fighter dmg", 0f,
                    original[4], 0f, original[6], 0f, original[8], 0f, original[10], 0f,
                    original[12], 0f, original[14], 0f, "Ftr kills", 0f, "Msl kills", 0f
            };
            float availableWidth = width - (COLUMN_WIDTHS.length - 1) * 3f;
            for (int i = 0; i < COLUMN_WIDTHS.length; i++) columns[i * 2 + 1] = availableWidth * COLUMN_WIDTHS[i];
            return columns;
        }
    }
}
