package fleettrials;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.impl.campaign.intel.events.sd.SDResolution;
import com.fs.starfarer.api.impl.campaign.missions.FleetCreatorMission;
import com.fs.starfarer.api.impl.campaign.missions.hub.HubMissionWithTriggers.*;
import com.fs.starfarer.api.util.Misc;
import org.lwjgl.util.vector.Vector2f;
import java.util.List;
import java.util.Random;
import static com.fs.starfarer.api.impl.campaign.ids.Skills.*;

// Running SDResolution would also schedule the ambush in the player's campaign.
enum Askonia {
    EXECUTIVE("executive","Executive Armada","Tri-Tachyon / Level 15 executive. Advanced Radiant and four Advanced Auroras."),
    UPGRADED("executive_upgraded","Executive Armada - Upgraded","Tri-Tachyon / Level 15 executive. Restricted Radiant, Classified and Restricted Auroras."),
    MERCENARY("mercenary","Mercenary Force","Diktat-backed mercenaries / Level 15 commander. Seven Alpha Cores and three unofficered Herons.");

    final Opponents.Preset preset;

    Askonia(String key,String label,String description) {
        preset=new Opponents.Preset("askonia/"+key,Opponents.Category.PATROLS,label,description,1,0,null,null);
    }

    CampaignFleetAPI generate(Random random) {
        boolean merc=this==MERCENARY;
        var m=new FleetCreatorMission(random);
        m.beginFleet();
        m.triggerCreateFleet(FleetSize.LARGE,merc?FleetQuality.SMOD_3:FleetQuality.SMOD_2,
                merc?Factions.MERCENARY:Factions.TRITACHYON,FleetTypes.PATROL_LARGE,new Vector2f());
        m.triggerGetFleetParams().maxNumShips=20;
        m.triggerSetFleetDoctrineComp(merc?5:3,0,merc?0:2);
        m.triggerSetFleetCommander(commander(random));
        m.triggerSetFleetOfficers(OfficerNum.FC_ONLY,OfficerQuality.DEFAULT);
        m.triggerSetFleetFaction(merc?Factions.INDEPENDENT:Factions.TRITACHYON);
        m.triggerFleetAddTugsFlag(2);
        m.triggerFleetSetNoFactionInName();
        var fleet=m.createFleet();
        if (fleet!=null) configure(fleet,random);
        return fleet;
    }

    PersonAPI commander(Random random) {
        if (this==MERCENARY) {
            var p=human(Factions.MERCENARY,random,List.of(COORDINATED_MANEUVERS,WOLFPACK_TACTICS,CREW_TRAINING,
                    FIGHTER_UPLINK,CARRIER_GROUP,OFFICER_TRAINING,OFFICER_MANAGEMENT,BEST_OF_THE_BEST,
                    SUPPORT_DOCTRINE,NAVIGATION,SENSORS,ELECTRONIC_WARFARE,FLUX_REGULATION,PHASE_CORPS,AUTOMATED_SHIPS),
                    List.of());
            p.setRankId(Ranks.SPACE_CAPTAIN);
            return p;
        }
        var p=human(Factions.TRITACHYON,random,List.of(CREW_TRAINING,NAVIGATION,ELECTRONIC_WARFARE,
                FLUX_REGULATION,PHASE_CORPS,AUTOMATED_SHIPS,CYBERNETIC_AUGMENTATION),
                List.of(HELMSMANSHIP,IMPACT_MITIGATION,DAMAGE_CONTROL,FIELD_MODULATION,TARGET_ANALYSIS,
                        SYSTEMS_EXPERTISE,GUNNERY_IMPLANTS,ENERGY_WEAPON_MASTERY));
        p.setRankId(Ranks.SENIOR_EXECUTIVE);
        return p;
    }

    void configure(CampaignFleetAPI fleet,Random random) {
        var data=fleet.getFleetData();
        for (var ship:data.getMembersListCopy()) {
            if (!ship.isCivilian() && (this==MERCENARY || !ship.isFrigate())) data.removeFleetMember(ship);
            else if (ship.getCaptain()==fleet.getCommander()) ship.setCaptain(null);
        }
        data.setFlagship(SDResolution.addToFleet(fleet,this==MERCENARY?"kite_s_Command":"paragon_Executive",random));
        if (this==MERCENARY) mercenaries(fleet,random);
        else executive(fleet,random);
        data.sort();
    }

    private void executive(CampaignFleetAPI fleet,Random random) {
        // Roll either extreme of the Threat and Dweller turn-ins regardless of quest progress.
        boolean upgraded=this==UPGRADED;
        core(fleet,random,upgraded?"radiant_Restricted":"radiant_Advanced",ORDNANCE_EXPERTISE);
        for (String variant:List.of("aurora_Advanced","aurora_Advanced",
                upgraded?"aurora_Classified":"aurora_Advanced",upgraded?"aurora_Restricted":"aurora_Advanced")) {
            SDResolution.addToFleet(fleet,variant,random).setCaptain(human(Factions.TRITACHYON,random,
                    List.of(GUNNERY_IMPLANTS,COMBAT_ENDURANCE),
                    List.of(HELMSMANSHIP,ENERGY_WEAPON_MASTERY,FIELD_MODULATION,TARGET_ANALYSIS,SYSTEMS_EXPERTISE)));
        }
        for (int i=0;i<4;i++) {
            SDResolution.addToFleet(fleet,"medusa_Advanced",random).setCaptain(human(Factions.TRITACHYON,random,
                    List.of(FIELD_MODULATION,TARGET_ANALYSIS,COMBAT_ENDURANCE),List.of(HELMSMANSHIP,SYSTEMS_EXPERTISE)));
        }
    }

    private static void mercenaries(CampaignFleetAPI fleet,Random random) {
        for (int i=0;i<7;i++) core(fleet,random,"lumen_Mercenary",COMBAT_ENDURANCE);
        // The Diktat's hired pilots come from Tri-Tachyon in SDResolution.
        for (int i=0;i<6;i++) {
            SDResolution.addToFleet(fleet,"eagle_LG_Mercenary",random).setCaptain(human(Factions.TRITACHYON,random,
                    List.of(GUNNERY_IMPLANTS,TARGET_ANALYSIS,COMBAT_ENDURANCE,BALLISTIC_MASTERY),
                    List.of(HELMSMANSHIP,FIELD_MODULATION)));
        }
        for (int i=0;i<4;i++) {
            SDResolution.addToFleet(fleet,"afflictor_Mercenary",random).setCaptain(human(Factions.TRITACHYON,random,
                    List.of(GUNNERY_IMPLANTS,COMBAT_ENDURANCE,BALLISTIC_MASTERY,SYSTEMS_EXPERTISE),
                    List.of(HELMSMANSHIP,FIELD_MODULATION)));
        }
        // Support Doctrine needs these flight decks to stay unofficered.
        for (int i=0;i<3;i++) SDResolution.addToFleet(fleet,"heron_Mercenary",random);
    }

    private static PersonAPI human(String faction,Random random,List<String> regular,List<String> elite) {
        var p=Global.getSector().getFaction(faction).createRandomPerson(random);
        p.setPersonality(Personalities.AGGRESSIVE);
        train(p,regular,elite);
        return p;
    }

    private static void core(CampaignFleetAPI fleet,Random random,String variant,String skill) {
        var plugin=Misc.getAICoreOfficerPlugin(Commodities.ALPHA_CORE);
        var p=plugin.createPerson(Commodities.ALPHA_CORE,fleet.getFaction().getId(),random);
        train(p,List.of(),List.of(HELMSMANSHIP,TARGET_ANALYSIS,IMPACT_MITIGATION,FIELD_MODULATION,
                GUNNERY_IMPLANTS,ENERGY_WEAPON_MASTERY,skill,SYSTEMS_EXPERTISE));
        SDResolution.addToFleet(fleet,variant,random).setCaptain(p);
    }

    private static void train(PersonAPI p,List<String> regular,List<String> elite) {
        var stats=p.getStats();
        stats.setSkipRefresh(true);
        try {
            stats.resetSkills();
            stats.setLevel(regular.size()+elite.size());
            for (String id:regular) stats.setSkillLevel(id,1);
            for (String id:elite) stats.setSkillLevel(id,2);
        } finally { stats.setSkipRefresh(false); }
    }
}
