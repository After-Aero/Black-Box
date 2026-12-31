package blackbox;

import com.fs.starfarer.api.impl.SharedSettings;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

final class MenuGreetings {
    private static final String CLEARED="aero_black_box.cleared";
    private static final String INTRO="< you have been cleared to conduct/undergo/partake. >";
    private static final String BALANCE="< seeking balance/confirmation? >";
    private static final String AGAIN="< again. good/enduring. >";
    private static final String PATTERN="< you found a type/pattern/tell. good/encouraging/boring. >";
    private static final List<String> REPORT_LINES=List.of(BALANCE,AGAIN,PATTERN);
    private static final List<String> LINES=List.of(
            INTRO,
            "< indecisive/out of visions? grown attached to Construct/Object/Container? >",
            "< back so soon/late? >",
            "< familiar... have we met/made you before? >",
            BALANCE,
            AGAIN,
            "< user/builder/slave's continued interest has been noted/reciprocated. >",
            "< take your time. we have plenty of yours/ours/forever. >",
            "< which one of them/version/possibilities are you today? >",
            "< you may change your mind. already more like Construct/Object/Container? >",
            PATTERN,
            "< getting the hang of it/us/we? >");

    private final Random random;
    private final List<String> remaining=new ArrayList<>();
    private String previous;

    static String report(String firstCombat) {
        return REPORT_LINES.get(Math.floorMod(firstCombat.hashCode(),REPORT_LINES.size()));
    }

    MenuGreetings(Random random) {
        this.random=random;
        shuffle();
    }

    String onOpen() {
        if (SharedSettings.optBoolean(CLEARED,false)) return onReturn();
        SharedSettings.setBoolean(CLEARED,true);
        SharedSettings.saveIfNeeded();
        remaining.remove(INTRO);
        return INTRO;
    }

    String onReturn() {
        if (remaining.isEmpty()) shuffle();
        previous=remaining.remove(0);
        return previous;
    }

    private void shuffle() {
        remaining.addAll(LINES);
        Collections.shuffle(remaining,random);
        if (remaining.get(0).equals(previous)) Collections.swap(remaining,0,1);
    }
}
