package blackbox.dcr;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.SettingsAPI;
import data.scripts.combatanalytics.ExportFileWrite;
import data.scripts.combatanalytics.util.Settings;
import java.util.regex.Pattern;

final class ReportRows {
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

    private static final String FOLDER = "DetailedCombatResults/";
    private static final Pattern COMBAT_ID = Pattern.compile("[a-zA-Z0-9_-]+");

    // Older builds supplied one .data and Starsector supplied the other.
    String legacy(String id) {
        if (id == null || !COMBAT_ID.matcher(id).matches()) return "";
        String file = prefix + id + ".data";
        SettingsAPI settings = Global.getSettings();
        for (String path : new String[]{FOLDER + file, file}) {
            try {
                if (!settings.fileExistsInCommon(path)) continue;
                StringBuilder rows = new StringBuilder();
                for (String line : settings.readTextFileFromCommon(path).split("\\R")) {
                    if (line.startsWith(id + "\t") && line.split("\t",-1).length == columns)
                        rows.append(line).append("\r\n");
                }
                if (rows.length() > 0) return rows.toString();
            } catch (Exception ex) {
                Global.getLogger(ReportRows.class).warn("Could not read " + path, ex);
            }
        }
        return "";
    }

    String append(String original, StringBuilder rows, boolean canSplit) {
        if (rows.length() == 0) return original;
        String suffix = "\r\n" + title + "\r\n" + header + rows;
        // A Black Box fight can span multiple files. Campaign exports still use DCR's single file.
        if (original.length() + suffix.length() > ExportFileWrite.GAME_LIMIT
                && !canSplit && Settings.enforceExportSizeLimit()) {
            Global.getLogger(ReportRows.class).warn(title + " omitted to keep the DCR export under its size limit");
            return original;
        }
        return original + suffix;
    }

}
