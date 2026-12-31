package data.scripts.combatanalytics;

import blackbox.ExportFiles;
import blackbox.dcr.CombatDetails;
import data.scripts.combatanalytics.damagedetection.DamageDetectorResult;
import data.scripts.combatanalytics.data.CombatGoal;
import data.scripts.combatanalytics.data.CombatResult;
import data.scripts.combatanalytics.data.Ship;
import data.scripts.combatanalytics.util.Settings;
import java.io.IOException;
import java.util.List;

/** Automatic export and the Intel button write the same DCR data to the same place. */
public final class BlackBoxResult extends CombatResult {
    private final String stem;
    public final transient CombatDetails details;

    public BlackBoxResult(DamageDetectorResult raw,String faction,String fleet,List<Ship> ships,String stem) {
        super(raw.combatId,faction,fleet,System.currentTimeMillis(),raw.damages,raw.combatDurationSeconds,CombatGoal.BATTLE,ships);
        this.stem=stem;
        details=CombatDetails.simulation(raw.combatId);
    }

    public record Export(String firstFile, CombatDataExporter.Result receipt) {}

    public Export export() throws IOException {
        String tsv=CombatDataExporter.toTsv(List.of(this));
        boolean enforce=Settings.enforceExportSizeLimit();
        String path;
        boolean split=tsv.length()>ExportFileWrite.GAME_LIMIT && enforce;
        if (split) {
            path=ExportFiles.writeParts(stem,tsv);
        } else {
            ExportFileWrite.begin(tsv,!enforce);
            try {
                ExportFiles.write(stem+".tsv",tsv);
            } finally {
                ExportFileWrite.end();
            }
            path="saves/common/"+stem+".tsv";
        }
        var receipt=new CombatDataExporter.Result(path,1,weaponShipDamages==null?0:weaponShipDamages.length,false);
        return new Export(stem+(split?"_part001.tsv":".tsv"),receipt);
    }
}
