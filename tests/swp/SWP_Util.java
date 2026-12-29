package data.scripts.util;

import data.scripts.SWPModPlugin;

public class SWP_Util {
    public enum RequiredFaction {
        NONE, DIABLE, IMPERIUM;
        public boolean isLoaded() { return this==NONE || this==DIABLE && SWPModPlugin.diableExists; }
    }
}
