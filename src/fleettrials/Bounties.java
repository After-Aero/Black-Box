package fleettrials;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.impl.campaign.ids.*;
import org.magiclib.bounty.*;
import org.magiclib.util.*;
import java.util.*;

final class Bounties {
    static final Set<String> SPECIAL = Set.of("diable_signal_lost","diable_gulf","diable_virtuous",
            "diable_damned_tania","diable_damned_diable");

    static boolean authored(String id) {
        return SPECIAL.contains(id) && Global.getSettings().getModManager().isModEnabled("diableavionics");
    }
    static boolean crewRule(String id, MagicBountySpec spec) {
        return spec.existing_target_memkey==null && spec.job_pick_script!=null
                && spec.job_pick_script.startsWith("DAFleetPicked_")
                && Global.getSettings().getModManager().isModEnabled("diableavionics")
                && Diable.hasCrewRule(id,spec.job_pick_script);
    }

    static boolean ordo(String id,MagicBountySpec spec) {
        return id.matches("afleettestingmod_Ordo_[1-4]") && ("AFTMOrdo"+id.charAt(id.length()-1)+"Picked").equals(spec.job_pick_script);
    }

    static String label(String id) {
        var spec=MagicBountyLoader.BOUNTIES.get(id);
        String job=Objects.toString(spec.job_name,id);
        String fleet=switch (id) {
            case "diable_virtuous" -> "The Last Line";
            case "diable_gulf" -> "Gulf";
            default -> spec.fleet_name;
        };
        return fleet==null || fleet.isBlank() || job.equals(fleet) ? job : job+" / "+fleet;
    }
    static List<String> find(String query) {
        var q=query.strip().toLowerCase(Locale.ROOT);
        return MagicBountyLoader.BOUNTIES.keySet().stream().filter(k ->
            (label(k)+" "+k+" "+MagicBountyLoader.BOUNTIES.get(k).fleet_faction).toLowerCase(Locale.ROOT).contains(q))
            .sorted(Comparator.comparing(Bounties::label,String.CASE_INSENSITIVE_ORDER).thenComparing(k->k)).toList();
    }

    static int desiredFP(int minimum,float scale,int player) {
        return minimum<=0 || scale<=0 ? minimum : Math.round(minimum+Math.max(0,scale*(player-minimum)));
    }

    static CampaignFleetAPI build(MagicBountySpec s) {
        var captain=s.target_importantPersonId!=null
                ? Fleets.person(Global.getSector().getImportantPeople().getPerson(s.target_importantPersonId))
                : MagicCampaign.createCaptainBuilder(MagicTxt.nullStringIfEmpty(s.fleet_composition_faction))
                .setIsAI(s.target_aiCoreId!=null).setAICoreType(s.target_aiCoreId)
                .setFirstName(MagicTxt.nullStringIfEmpty(s.target_first_name))
                .setLastName(MagicTxt.nullStringIfEmpty(s.target_last_name))
                .setPortraitId(MagicTxt.nullStringIfEmpty(s.target_portrait)).setGender(s.target_gender)
                .setRankId(MagicTxt.nullStringIfEmpty(s.target_rank)).setPostId(MagicTxt.nullStringIfEmpty(s.target_post))
                .setPersonality(MagicTxt.nullStringIfEmpty(s.target_personality)).setLevel(s.target_level)
                .setEliteSkillsOverride(s.target_elite_skills).setSkillPreference(s.target_skill_preference)
                .setSkillLevels(s.target_skills).create();
        var result=MagicCampaign.createFleetBuilder()
                .setFleetName(s.fleet_name).setFleetFaction(s.fleet_faction).setFleetType(FleetTypes.PERSON_BOUNTY_FLEET)
                .setFlagshipName(s.fleet_flagship_name).setFlagshipVariant(s.fleet_flagship_variant)
                .setFlagshipAutofit(s.fleet_flagship_autofit).setFlagshipAlwaysRecoverable(s.fleet_flagship_alwaysRecoverable)
                .setCaptain(captain).setSupportFleet(s.fleet_preset_ships).setSupportAutofit(s.fleet_preset_autofit)
                .setMinFP(desiredFP(s.fleet_min_FP,s.fleet_scaling_multiplier,Global.getSector().getPlayerFleet().getFleetPoints()))
                .setReinforcementFaction(s.fleet_composition_faction).setQualityOverride(s.fleet_composition_quality)
                .setAssignment(s.fleet_behavior).setAttitude(s.fleet_attitude).setTransponderOn(s.fleet_transponder)
                .setVariantsPath(MagicVariables.VARIANT_PATH).create();
        if (result==null) throw new IllegalStateException("MagicLib could not build this fleet");
        return result;
    }

    static CampaignFleetAPI snapshot(String id) throws Exception {
        var spec=Objects.requireNonNull(MagicBountyLoader.BOUNTIES.get(id),"Bounty no longer loaded");
        boolean existing=!authored(id) && spec.existing_target_memkey!=null;
        CampaignFleetAPI source;
        if (existing) {
            source=MagicBountyCoordinator.getExistingTarget(spec.existing_target_memkey);
            if (source==null) throw new IllegalArgumentException("Required fleet is absent in this save ("+spec.existing_target_memkey+")");
        } else {
            source=authored(id) ? Diable.create(id,spec) : build(spec);
            if (source==null) throw new IllegalArgumentException("Fleet factory failed for "+id);
            source.inflateIfNeeded();
            if (crewRule(id,spec)) Diable.applyCrewRule(id,source,spec);
            else if (Adversary.supports(id,spec.job_pick_script)) Adversary.apply(id,source);
            else if (ordo(id,spec)) com.fs.starfarer.api.impl.campaign.procgen.themes.RemnantSeededFleetManager
                    .initRemnantFleetProperties(null,source,false);
        }
        var copy=Fleets.copy(source,1);
        copy.addTag(MagicBountyLoader.BOUNTY_FLEET_TAG);
        copy.addTag(id);
        var memory=copy.getMemoryWithoutUpdate();
        if (spec.existing_target_memkey!=null) memory.set(spec.existing_target_memkey,true);
        if (spec.job_memKey!=null) memory.set(spec.job_memKey,true);
        if (spec.fleet_memory_flags!=null) for (String flag:spec.fleet_memory_flags)
            memory.set(flag.startsWith("$") ? flag : "$"+flag,true);
        if (spec.fleet_no_retreat) memory.set(MemFlags.FLEET_FIGHT_TO_THE_LAST,true);
        if (!existing) for (var ship:copy.getFleetData().getMembersListCopy())
            ship.getRepairTracker().setCR(ship.getRepairTracker().getMaxCR());
        return copy;
    }
}
