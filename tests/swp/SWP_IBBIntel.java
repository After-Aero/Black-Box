package data.scripts.campaign.intel;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.CampaignEventListener.FleetDespawnReason;
import com.fs.starfarer.api.campaign.listeners.FleetEventListener;
import com.fs.starfarer.api.characters.PersonAPI;
import data.scripts.util.SWP_Util.RequiredFaction;

public class SWP_IBBIntel implements FleetEventListener {
    public enum FamousBountyStage {
        STAGE_UNDINE(RequiredFaction.NONE,"Undine"), STAGE_GULF(RequiredFaction.DIABLE,"Gulf"),
        STAGE_YAMATO(RequiredFaction.IMPERIUM,"Yamato"), STAGE_BROKEN(RequiredFaction.NONE,"Broken");
        public final RequiredFaction mod;
        public final String flagshipName;
        public final String firstName,lastName;
        public final int level;
        FamousBountyStage(RequiredFaction mod,String name) {
            this.mod=mod;
            flagshipName=name;
            firstName="Test";
            lastName="Captain";
            level=10;
        }
    }

    private FamousBountyStage thisStage;
    private PersonAPI person;
    private SectorEntityToken hideoutLocation;
    public static int rolls;
    public static CampaignFleetAPI last;

    public void init() { throw new AssertionError("Touched the bounty tracker"); }
    public void start() { throw new AssertionError("Started a real bounty"); }
    public PersonAPI initPerson(FactionAPI faction) {
        assert thisStage!=null && faction.getId().equals("famous_bounty");
        return Global.getFactory().createPerson();
    }
    private void spawnFleet() {
        if (thisStage==FamousBountyStage.STAGE_BROKEN) return;
        rolls++;
        last=Global.getFactory().createEmptyFleet("famous_bounty",thisStage.flagshipName,true);
        last.setCommander(person);
        last.getFleetData().addFleetMember(thisStage.flagshipName).setCaptain(person);
        last.getFleetData().addFleetMember("escort").setCaptain(Global.getFactory().createPerson());
        hideoutLocation.getContainingLocation().addEntity(last);
    }
    public void reportFleetDespawnedToListener(CampaignFleetAPI fleet,FleetDespawnReason reason,Object param) {}
    public void reportBattleOccurred(CampaignFleetAPI fleet,CampaignFleetAPI winner,BattleAPI battle) {}
}
