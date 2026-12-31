package data.scripts.world.campaign;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SectorEntityToken;

// Each Tania builder adds its fleet to the supplied anchor's location.
public class tania_mission_unlocker_per_rep {
    public static void spawn(SectorEntityToken anchor,String id) {
        var fleet=Global.getFactory().createEmptyFleet("tania",id,true);
        fleet.getFleetData().addFleetMember(id).setCaptain(fleet.getCommander());
        anchor.getContainingLocation().addEntity(fleet);
    }

    public static void addFleetRamirez(SectorEntityToken anchor) { spawn(anchor,"tania/ramirez"); }
    public static void addSpyFleet(SectorEntityToken anchor) { spawn(anchor,"tania/spies"); }
    public static void addSentinelFleet(SectorEntityToken anchor) { spawn(anchor,"tania/sentinel"); }
    public static void addMontressorFleet(SectorEntityToken anchor) { spawn(anchor,"tania/montressor"); }
    public static void addcreateDarkScavengerFleet(SectorEntityToken anchor) { spawn(anchor,"tania/scavenger"); }
}
