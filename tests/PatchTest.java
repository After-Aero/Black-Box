package fleettrials.dcr;
import com.fs.starfarer.api.*;
import java.util.*;
import java.io.File;
import patchlib.agent.AgentMain;
public class PatchTest {
    static ModSpecAPI mod(String path,String id) {
        File jar = new File(path).getAbsoluteFile();
        return EmpRegression.mock(ModSpecAPI.class,(s,a)->switch(s){
            case "getName","getId" -> id;
            case "getPath" -> jar.getParent();
            case "getJars" -> List.of(jar.getName());
            default -> null;
        });
    }
    public static void main(String[] args) throws Exception {
        var mods=List.of(mod(args[0],"DetailedCombatResults"),mod(args[1],"aero_fleet_trials"));
        var mm=EmpRegression.mock(ModManagerAPI.class,(s,a)->s.equals("getEnabledModsCopy")?mods:null);
        Global.setSettings(EmpRegression.mock(SettingsAPI.class,(s,a)->s.equals("getModManager")?mm:null));
        AgentMain.init(PatchTest.class.getClassLoader());
        Class.forName("com.fs.starfarer.combat.CombatEngine",false,PatchTest.class.getClassLoader());
        Class.forName("com.fs.starfarer.combat.CombatState",false,PatchTest.class.getClassLoader());
        Class.forName("data.scripts.combatanalytics.IntelCombatReport",false,PatchTest.class.getClassLoader());
        Class.forName("com.fs.starfarer.combat.ai.admiral.AdmiralAI",false,PatchTest.class.getClassLoader());
        Class.forName("data.scripts.combatanalytics.damagedetection.DamageDetector",false,PatchTest.class.getClassLoader());
        // RC10's reinforcement controller, matched by DeployAllPatch in the game.
        Class.forName("com.fs.starfarer.combat.ai.admiral.void",false,PatchTest.class.getClassLoader());
        EmpRegression.main(new String[]{"patched"});
        fleettrials.TrialIntelTests.run();
        fleettrials.ObjectiveTests.run();
    }
}
