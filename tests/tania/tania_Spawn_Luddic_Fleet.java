package data.scripts.headache_rulescmd;

import com.fs.starfarer.api.campaign.SectorEntityToken;
import static data.scripts.world.campaign.tania_mission_unlocker_per_rep.spawn;

public class tania_Spawn_Luddic_Fleet {
    public static void addLuddicRevengeFleet(SectorEntityToken anchor) { spawn(anchor,"tania/church"); }
}
