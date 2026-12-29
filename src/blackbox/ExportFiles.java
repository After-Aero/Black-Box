package blackbox;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.SettingsAPI;
import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectMethodCall;

import java.io.IOException;

@Patch(target=@ClassMatch(subtype=SettingsAPI.class))
public final class ExportFiles {
    private ExportFiles() {}
    private static final ThreadLocal<String> active=new ThreadLocal<>();

    static void write(String file,String text) throws IOException {
        active.set(file);
        try {
            Global.getSettings().writeTextFileToCommon(file,text);
        } finally {
            active.remove();
        }
    }

    // Drop only the final suffix on our own exports. Keep the game's temporary file and size checks.
    @RedirectMethodCall(
            target=@MethodMatch(methodName="writeTextFileToCommon",parameterTypes={String.class,String.class}),
            owner=@ClassMatch(type=StringBuilder.class),
            call=@MethodMatch(methodName="append",parameterTypes=String.class))
    public static void append(MethodCallContext context) {
        if (".data".equals(context.getCallArg(0)) && context.getArg(0)==active.get())
            context.setCallArg(0,"");
        context.setResult(context.call());
    }
}
