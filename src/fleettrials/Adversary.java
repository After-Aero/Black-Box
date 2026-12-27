package fleettrials;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.ids.Ranks;
import com.fs.starfarer.api.util.Misc;
import org.json.JSONObject;
import java.util.List;

// Combat setup from Tranquility's Adversary 8.0.0 AdversaryBountyPick.
// Only run on newly built fleets. The campaign rule looks up a live job and can move it.
final class Adversary {
    static final String OFFICERS="data/config/modFiles/magicBounty_officers.json";
    static final String APPLIED="aero_fleet_trials_adversary_setup";
    static final String EXCEPTIONAL="$exceptionalSleeperPodOfficer";
    private enum Setup { STANDARD, ARMORED, CREWS, REMNANT, HORIZON, ZIGGURAT, STATION, ULTRA }

    private static Setup setup(String id) {
        return switch (id) {
            case "adversary_TriTachyon_Wolfpack", "adversary_Pirates_Derelict",
                 "adversary_Persean_Cruiser", "adversary_LuddicChurch_Carrier",
                 "adversary_LuddicPath_Heretics", "adversary_Hegemony_Penal",
                 "adversary_Persean_Combined_Arms", "adversary_TriTachyon_Wolfpack_Plus",
                 "adversary_LuddicPath_Missile", "adversary_Swarm_Kite", "adversary_Swarm_Omen" -> Setup.STANDARD;
            case "adversary_Hegemony_Armored" -> Setup.ARMORED;
            case "adversary_Independent_Phase", "adversary_SindrianDiktat_Beam",
                 "adversary_Derelict_Operations" -> Setup.CREWS;
            case "adversary_Remnant_Plus_Plus" -> Setup.REMNANT;
            case "adversary_Event_Horizon" -> Setup.HORIZON;
            case "adversary_Ziggurat_Plus" -> Setup.ZIGGURAT;
            case "adversary_Station_Low_Tech", "adversary_Station_Midline",
                 "adversary_Station_High_Tech", "adversary_Station_Remnant" -> Setup.STATION;
            case "adversary_Ultra_Omega", "adversary_Ultra_Threat", "adversary_Ultra_Dweller",
                 "adversary_Ultra_Maw", "adversary_Ultra_Fabricator", "adversary_Ultra_Tesseract" -> Setup.ULTRA;
            default -> null;
        };
    }

    static boolean supports(String id,String script) {
        return setup(id)!=null && ("Adversary"+id.substring("adversary_".length()).replace("_","")+"Picked").equals(script)
                && Global.getSettings().getModManager().isModEnabled("adversary");
    }

    static void apply(String id,CampaignFleetAPI fleet) throws Exception {
        var mode=setup(id);
        var profiles=Global.getSettings().loadJSON(OFFICERS,"adversary").optJSONObject(id);
        if (profiles==null || (profiles.length()==0 && mode!=Setup.HORIZON))
            throw new IllegalStateException("Missing Adversary officer definitions for "+id);
        var command=fleet.getCommanderStats();
        if (mode==Setup.STANDARD) command.setSkillLevel("officer_training",0);
        if (mode==Setup.STANDARD || mode==Setup.ARMORED) command.setSkillLevel("hull_restoration",0);
        if (mode==Setup.REMNANT) command.setSkillLevel("crew_training",0);
        if (mode==Setup.STATION) fleet.setStationMode(true);
        var data=fleet.getFleetData();
        var members=data.getMembersListCopy();
        data.setForceNoSync(true);
        try {
            for (var ship:members) {
                if (mode==Setup.HORIZON) {
                    horizon(ship);
                    continue;
                }
                if (ship.isFlagship()) continue;
                var profile=profiles.optJSONObject(ship.getHullId());
                // Tranquility deliberately leaves some hulls unofficered.
                if (profile==null) {
                    ship.setCaptain(null);
                    continue;
                }
                var officer=create(profile.getString("officer_faction"),profile.optString("officer_personality","steady"),
                        profile.optString("officer_aiCoreId",null));
                var stats=officer.getStats();
                stats.setSkipRefresh(true);
                stats.setLevel(profile.getInt("officer_level"));
                ship.setCaptain(officer);
                var skills=profile.getJSONObject("officer_skills");
                for (var it=skills.keys();it.hasNext();) {
                    String skill=(String)it.next();
                    // Zeroes explicitly remove skills supplied by the core plugin.
                    stats.setSkillLevel(skill,skills.getInt(skill));
                }
                stats.setSkipRefresh(false);
                if (mode==Setup.ZIGGURAT || (mode==Setup.ULTRA && stats.getLevel()==7))
                    officer.getMemoryWithoutUpdate().set(EXCEPTIONAL,true);
            }
        } finally { data.setForceNoSync(false); }
        fleet.forceSync();
        fleet.updateCounts();
        fleet.addTag(APPLIED);
    }

    private static PersonAPI create(String faction,String personality,String core) {
        if (core!=null) return Misc.getAICoreOfficerPlugin(core).createPerson(core,faction,null);
        var person=Global.getSector().getFaction(faction).createRandomPerson();
        person.setPersonality(personality);
        person.setRankId(Ranks.SPACE_LIEUTENANT);
        person.setPostId(Ranks.POST_OFFICER);
        return person;
    }

    // Event Horizon defines its captains and refits in Java. Its JSON entry is empty.
    private static void horizon(FleetMemberAPI ship) {
        var v=ship.getVariant().clone();
        ship.setVariant(v,false,false);
        v.addPermaMod("insulatedengine",true);
        if ("Lion's Guard".equals(ship.getHullSpec().getManufacturer())) {
            v.getSModdedBuiltIns().add("solar_shielding");
            v.addPermaMod("hardenedshieldemitter",true);
            v.addSuppressedMod("andrada_mods");
        } else v.addPermaMod("solar_shielding",true);
        if (ship.isFlagship()) return;

        String name=switch (ship.getHullId()) {
            case "onslaught_xiv" -> "Mars";
            case "conquest" -> "Victoria";
            default -> null;
        };
        var captain=create("mercenary","steady",null);
        var stats=captain.getStats();
        stats.setSkipRefresh(true);
        stats.setLevel(name==null?10:14);
        ship.setCaptain(captain);
        for (String skill:List.of("helmsmanship","combat_endurance","impact_mitigation","damage_control",
                "field_modulation","target_analysis","systems_expertise","gunnery_implants","ordnance_expert","polarized_armor"))
            stats.setSkillLevel(skill,2);
        if (name!=null) {
            ship.setShipName(name);
            for (String skill:List.of("ballistic_mastery","point_defense","missile_specialization","energy_weapon_mastery"))
                stats.setSkillLevel(skill,2);
        } else {
            if (v.hasHullMod("dedicated_targeting_core")) {
                v.removeMod("dedicated_targeting_core");
                v.addMod("targetingunit");
            }
            v.addPermaMod("autorepair",true);
        }
        captain.getMemoryWithoutUpdate().set(EXCEPTIONAL,true);
        stats.setSkipRefresh(false);
    }
}
