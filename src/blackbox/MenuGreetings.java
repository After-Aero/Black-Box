package blackbox;

import com.fs.starfarer.api.impl.SharedSettings;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

final class MenuGreetings {
    private static final String CLEARED="aero_black_box.cleared";
    private static final String INTRO="< You have been cleared to conduct/undergo/partake. >";
    private static final String BALANCE="< Seeking balance/confirmation? >";
    private static final String AGAIN="< Again. Good/Enduring. >";
    private static final String PATTERN="< You found a type/pattern/tell. Good/Encouraging/Boring. >";
    private static final List<String> REPORT_LINES=List.of(BALANCE,AGAIN,PATTERN);
    private static final List<String> LINES=List.of(
            INTRO,
            "< Indecisive/Out of visions? Grown attached to Construct/Object/Container? >",
            "< Back so soon/late? >",
            "< Familiar... Have we met/made you before? >",
            BALANCE,
            AGAIN,
            "< User/Builder/Slave's continued interest has been noted/reciprocated. >",
            "< Take your time. We have plenty of yours/ours/forever. >",
            "< Which one of them/version/possibilities are you today? >",
            "< You may change your mind. Already more like Construct/Object/Container? >",
            PATTERN,
            "< Getting the hang of it/us/we? >");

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
