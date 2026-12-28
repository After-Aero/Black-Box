package fleettrials;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.ids.Ranks;
import com.fs.starfarer.api.util.Misc;
import org.json.JSONObject;
import org.json.JSONException;
import java.util.*;

// Combat setup from Tranquility's Adversary 8.0.0 AdversaryBountyPick.
// Only run on newly built fleets. The campaign rule looks up a live job and can move it.
final class Adversary {
    static final String OFFICERS="data/config/modFiles/magicBounty_officers.json";
    static final String APPLIED="aero_fleet_trials_adversary_setup";
    static final String EXCEPTIONAL="$exceptionalSleeperPodOfficer";
    private enum Setup { STANDARD, ARMORED, CREWS, REMNANT, HORIZON, ZIGGURAT, STATION, ULTRA }

    private record Officer(String faction,String personality,String core,int level,Map<String,Integer> skills) {
        static Officer read(JSONObject p) throws JSONException {
            String faction=p.getString("officer_faction");
            int level=p.getInt("officer_level");
            if (faction.isBlank() || level<1) throw new JSONException("Invalid officer level or faction");
            var values=p.getJSONObject("officer_skills");
            var skills=new LinkedHashMap<String,Integer>();
            for (var keys=values.keys();keys.hasNext();) {
                String skill=(String)keys.next();
                skills.put(skill,values.getInt(skill));
            }
            return new Officer(faction,p.optString("officer_personality","steady"),p.optString("officer_aiCoreId",null),level,skills);
        }
    }

    private static Map<String,Map<String,Officer>> officers;

    static void reset() { officers=null; }

    // Only the changes buried in AdversaryBountyPick need a job ID here.
    private static Setup setup(String id) {
        return switch (id) {
            case "adversary_TriTachyon_Wolfpack", "adversary_Pirates_Derelict",
                 "adversary_Persean_Cruiser", "adversary_LuddicChurch_Carrier",
                 "adversary_LuddicPath_Heretics", "adversary_Hegemony_Penal",
                 "adversary_Persean_Combined_Arms", "adversary_TriTachyon_Wolfpack_Plus",
                 "adversary_LuddicPath_Missile", "adversary_Swarm_Kite", "adversary_Swarm_Omen" -> Setup.STANDARD;
            case "adversary_Hegemony_Armored" -> Setup.ARMORED;
            case "adversary_Remnant_Plus_Plus" -> Setup.REMNANT;
            case "adversary_Event_Horizon" -> Setup.HORIZON;
            case "adversary_Ziggurat_Plus" -> Setup.ZIGGURAT;
            case "adversary_Station_Low_Tech", "adversary_Station_Midline",
                 "adversary_Station_High_Tech", "adversary_Station_Remnant" -> Setup.STATION;
            case "adversary_Ultra_Omega", "adversary_Ultra_Threat", "adversary_Ultra_Dweller",
                 "adversary_Ultra_Maw", "adversary_Ultra_Fabricator", "adversary_Ultra_Tesseract" -> Setup.ULTRA;
            default -> Setup.CREWS;
        };
    }

    static boolean officersOnly(String id) { return setup(id)==Setup.CREWS; }

    static boolean supports(String id,String trigger) {
        if (!PickRules.calls("adversary",trigger,"AdversaryBountyPick",id)) return false;
        if (officers==null) officers=readOfficers();
        return officers.containsKey(id);
    }

    private static Map<String,Map<String,Officer>> readOfficers() {
        var result=new HashMap<String,Map<String,Officer>>();
        try {
            var all=Global.getSettings().loadJSON(OFFICERS,"adversary");
            for (var jobs=all.keys();jobs.hasNext();) {
                String id=(String)jobs.next();
                try {
                    var defs=all.getJSONObject(id);
                    if (setup(id)==Setup.HORIZON ? defs.length()!=0 : defs.length()==0)
                        throw new JSONException("Unexpected officer list");
                    var crew=new HashMap<String,Officer>();
                    for (var hulls=defs.keys();hulls.hasNext();) {
                        String hull=(String)hulls.next();
                        if (hull.isBlank()) throw new JSONException("Missing hull ID");
                        crew.put(hull,Officer.read(defs.getJSONObject(hull)));
                    }
                    result.put(id,crew);
                } catch (JSONException e) {
                    Global.getLogger(Trials.class).warn("Skipping Adversary officer setup for "+id+" ("+e.getMessage()+")");
                }
            }
        } catch (Exception e) {
            Global.getLogger(Trials.class).warn("Could not read Adversary "+OFFICERS,e);
        }
        return result;
    }

    static void apply(String id,CampaignFleetAPI fleet) {
        var mode=setup(id);
        var profiles=Objects.requireNonNull(officers.get(id),"Missing Adversary officer definitions for "+id);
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
                var profile=profiles.get(ship.getHullId());
                // Tranquility deliberately leaves some hulls unofficered.
                if (profile==null) {
                    ship.setCaptain(null);
                    continue;
                }
                var officer=create(profile.faction,profile.personality,profile.core);
                var stats=officer.getStats();
                stats.setSkipRefresh(true);
                stats.setLevel(profile.level);
                ship.setCaptain(officer);
                // Zeroes explicitly remove skills supplied by the core plugin.
                profile.skills.forEach((skill,level)->stats.setSkillLevel(skill,level));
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
