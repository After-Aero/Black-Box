package blackbox;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.combat.BattleCreationContext;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.impl.campaign.missions.FleetCreatorMission;
import com.fs.starfarer.api.impl.campaign.missions.hub.HubMissionWithTriggers.*;
import data.campaign.procgen.GestaltSeededFleetManager;
import org.lwjgl.util.vector.Vector2f;
import java.util.*;
import static com.fs.starfarer.api.impl.campaign.ids.Skills.*;

enum Bultach {
    DORNDHE("Bultach Liberation Armada - DòrnDhè","Rionnagmor / If BCN Enduring Defense starts in reserve, Bultach deploys it automatically. On your side, it then fights as an ally."),
    PATROL(0),
    PATROL_5(5),
    PATROL_10(10),
    PATROL_15(15),
    MAXIMUM(20);

    private static final int MIN_POINTS=15, MAX_POINTS=40;
    final Opponents.Preset preset;
    private final int losses;
    private boolean unavailable;

    Bultach(int losses) {
        this.losses=losses;
        // Hubris adds two points per destroyed patrol before multiplying the roll by six.
        int bonusFP=Math.min(MAX_POINTS,losses*2)*6;
        String label="Gestalt patrol ("+(MIN_POINTS*6+bonusFP)+"-"+(MAX_POINTS*6+bonusFP)+" FP)";
        String stage=losses==0?"No patrols destroyed.":losses+" patrols destroyed in battle (+"+bonusFP+" FP).";
        preset=preset(label,"Hubris / "+stage+" Gestalt cores command every capital and some escorts. A Feregether can build more ships during combat.");
    }

    Bultach(String label,String description) {
        losses=0;
        preset=preset(label,description);
    }

    private Opponents.Preset preset(String label,String description) {
        return new Opponents.Preset("bultach/"+name().toLowerCase(Locale.ROOT),Opponents.Category.BULTACH,label,description,1,0,null,null);
    }

    static boolean enabled() { return Global.getSettings().getModManager().isModEnabled("ORK"); }
    static Bultach encounter(String id) { return valueOf(id.substring("bultach/".length()).toUpperCase(Locale.ROOT)); }
    boolean available() { return !unavailable && enabled(); }

    void configure(BattleCreationContext c) {
        if (this==DORNDHE) return;
        c.aiRetreatAllowed=false;
        c.fightToTheLast=true;
    }

    CampaignFleetAPI snapshot() {
        if (!available()) throw new IllegalStateException(preset.label()+" is unavailable.");
        try {
            var fleet=this==DORNDHE?armada():Patrol.create(losses);
            if (fleet==null || fleet.isEmpty()) throw new IllegalStateException("No ships generated for "+preset.label());
            Fleets.inflatePreview(fleet);
            fleet.forceSync();
            return Fleets.copy(fleet,1);
        } catch (LinkageError | AssertionError error) {
            unavailable=true;
            throw new IllegalStateException(preset.label()+" is unavailable until restart. Check starsector.log for "+preset.id()+".",error);
        }
    }

    // bt_PersonalFleetAdmiral1.spawnFleet always places the fleet in the real system.
    private static CampaignFleetAPI armada() {
        var home=Global.getSector().getEconomy().getMarket("dregruk");
        var location=home==null?new Vector2f(-5500,-19000):home.getLocationInHyperspace();
        var m=new FleetCreatorMission(new Random());
        m.beginFleet();
        m.triggerCreateFleet(FleetSize.MAXIMUM,FleetQuality.SMOD_2,"orks",FleetTypes.TASK_FORCE,location);
        m.triggerSetFleetOfficers(OfficerNum.MORE,OfficerQuality.UNUSUALLY_HIGH);
        m.triggerSetFleetCommander(admiral());
        m.triggerSetFleetFaction("orks");
        m.triggerSetPatrol();
        m.triggerFleetSetNoFactionInName();
        m.triggerFleetSetName("Bultach Liberation Armada");
        var fleet=m.createFleet();
        if (fleet==null || fleet.getFlagship()==null) throw new IllegalStateException("Missing Liberation Armada flagship");

        var data=fleet.getFleetData();
        var previous=fleet.getFlagship();
        var flagship=data.addFleetMember("ork_superdread_main_standard");
        flagship.setCaptain(previous.getCaptain());
        data.setFlagship(flagship);
        data.removeFleetMember(previous);
        flagship.setShipName("BCN Enduring Defense");
        data.sort();
        // The DòrnDhè alone needs 5,750 crew. The original task force can roll fewer.
        int missing=(int)Math.ceil(data.getMinCrew())-fleet.getCargo().getCrew();
        if (missing>0) fleet.getCargo().addCrew(missing);
        flagship.getRepairTracker().setCR(flagship.getRepairTracker().getMaxCR());
        return fleet;
    }

    private static PersonAPI admiral() {
        var existing=People.getPerson("bt_admiral1");
        if (existing!=null) return Fleets.person(existing);

        // bt_People skips the admiral entirely in saves without Mèinnearach.
        var p=Global.getSector().getFaction("orks").createRandomPerson();
        p.setPostId(Ranks.POST_OFFICER);
        p.setRankId(Ranks.SPACE_ADMIRAL);
        p.setPersonality(Personalities.AGGRESSIVE);
        var stats=p.getStats();
        for (String id:List.of(COMBAT_ENDURANCE,MISSILE_SPECIALIZATION,TARGET_ANALYSIS,FIELD_MODULATION,
                IMPACT_MITIGATION,HELMSMANSHIP,DAMAGE_CONTROL)) stats.setSkillLevel(id,2);
        stats.setSkillLevel(CREW_TRAINING,1);
        stats.setSkillLevel(SUPPORT_DOCTRINE,1);
        stats.setLevel(9);
        return p;
    }

    private static final class Patrol extends GestaltSeededFleetManager {
        private Patrol(SectorEntityToken anchor,int losses) {
            super(anchor,5,4,9,.5f,MIN_POINTS,MAX_POINTS);
            totalLost=losses;
        }

        static CampaignFleetAPI create(int losses) {
            var system=new PreviewSystem();
            var hubris=Global.getSector().getStarSystem("Hubris");
            if (hubris!=null) system.getLocation().set(hubris.getLocation());
            return new Patrol(system.createToken(0,0),losses).spawnFleet();
        }
    }
}
