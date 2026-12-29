package fleettrials;

import com.fs.starfarer.api.Global;
import java.util.*;

final class PickRules {
    static final String PATH="data/campaign/rules.csv";
    private static final Map<String,Map<String,String>> scripts=new HashMap<>();

    static void reset() { scripts.clear(); }

    static boolean calls(String mod,String trigger,String command,String id) {
        if (trigger==null || trigger.isBlank() || !Global.getSettings().getModManager().isModEnabled(mod)) return false;
        return (command+" "+id).equals(scripts.computeIfAbsent(mod,PickRules::read).get(trigger));
    }

    private static Map<String,String> read(String mod) {
        var result=new HashMap<String,String>();
        try {
            var rows=Global.getSettings().loadCSV(PATH,mod);
            for (int i=0;i<rows.length();i++) {
                var row=rows.getJSONObject(i);
                String key=row.optString("id").strip(), trigger=row.optString("trigger").strip();
                if (key.isEmpty() || key.startsWith("#") || trigger.isEmpty()) continue;
                String script=row.optString("conditions").isBlank()
                        ? row.optString("script").strip().replaceAll("[ \\t]+"," ") : "";
                // A second rule on the same trigger makes even a familiar pick command unsafe.
                result.merge(trigger,script,(a,b)->"");
            }
            return result;
        } catch (Exception e) {
            Global.getLogger(Trials.class).warn("Could not read "+mod+" "+PATH,e);
            return Map.of();
        }
    }
}
