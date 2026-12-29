package org.selkie.zea.fleets;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.characters.PersonAPI;

// Compile-only signatures for builds without Knights of Ludd.
public class ZeaFleetManager {
    public static CampaignFleetAPI spawnFleet(long seed,float mix,StarSystemAPI system,String faction,int min,int max) { throw new AssertionError(); }
    public static void setAICaptains(CampaignFleetAPI fleet) { throw new AssertionError(); }
    public static PersonAPI createAICaptain(String faction) { throw new AssertionError(); }
}
