package fleettrials.dcr;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.SettingsAPI;
import data.scripts.combatanalytics.data.CombatResult;
import data.scripts.combatanalytics.util.Settings;
import java.util.*;
import java.util.regex.Pattern;

/** Store plain rows outside the campaign save, keyed by DCR's own combat ID. */
public final class ReportRows {
    // Keep the last few fights available to the batch even if the file write fails.
    public static String missiles(String combatId) { return MissileReports.ROWS.load(combatId); }
    public static String emp(String combatId) { return EmpTracker.ROWS.load(combatId); }

    private final String prefix, title, header;
    private final int columns;

    ReportRows(String prefix, String title, String header) {
        this.prefix = prefix;
        this.title = title;
        this.header = header;
        this.columns = header.split("\t", -1).length;
    }

    static String clean(String value) {
        if (value == null) return "";
        String s = value.replace('\t',' ').replace('\n',' ').replace('\r',' ').replace('"','\'');
        String trimmed = s.stripLeading();
        return !trimmed.isEmpty() && "=+-@".indexOf(trimmed.charAt(0)) >= 0 ? "'" + s : s;
    }

    private final Map<String,String> recent = new LinkedHashMap<>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String,String> eldest) {
            return size() > 64;
        }
    };

    private String file(String id) { return prefix + id + ".data"; }
    private static final String FOLDER = "DetailedCombatResults/";
    private static final Pattern COMBAT_ID = Pattern.compile("[a-zA-Z0-9_-]+");

    void store(String id, String rows) {
        recent.put(id, rows);
        SettingsAPI settings = Global.getSettings();
        try {
            settings.writeTextFileToCommon(FOLDER + file(id), rows);
        } catch (Exception unavailableFolder) {
            try {
                settings.writeTextFileToCommon(file(id), rows);
            } catch (Exception ex) {
                Global.getLogger(ReportRows.class).warn(title + " for " + id + " are only in memory", ex);
            }
        }
    }

    String load(String id) {
        if (id == null || !COMBAT_ID.matcher(id).matches()) return "";
        String saved = recent.get(id);
        if (saved != null) return saved;
        SettingsAPI settings = Global.getSettings();
        for (String path : new String[]{FOLDER + file(id), file(id)}) {
            try {
                if (!settings.fileExistsInCommon(path)) continue;
                StringBuilder rows = new StringBuilder();
                for (String line : settings.readTextFileFromCommon(path).split("\\R")) {
                    if (line.startsWith(id + "\t") && line.split("\t",-1).length == columns)
                        rows.append(line).append("\r\n");
                }
                if (rows.length() > 0) {
                    saved = rows.toString();
                    recent.put(id, saved);
                    return saved;
                }
            } catch (Exception ex) {
                Global.getLogger(ReportRows.class).warn("Could not read " + path, ex);
            }
        }
        recent.put(id, "");
        return "";
    }

    String append(String original, List<CombatResult> results) {
        StringBuilder rows = new StringBuilder();
        for (CombatResult result : results) rows.append(load(result.combatId));
        if (rows.length() == 0) return original;
        String suffix = "\r\n" + title + "\r\n" + header + rows;
        if (original.length() + suffix.length() > 1048576 && Settings.enforceExportSizeLimit()) {
            Global.getLogger(ReportRows.class).warn(title + " omitted to keep the DCR export under its size limit");
            return original;
        }
        return original + suffix;
    }

}
