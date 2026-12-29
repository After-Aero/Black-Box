package fleettrials;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.impl.campaign.ids.*;
import org.magiclib.bounty.*;
import org.magiclib.util.*;
import java.util.*;

final class Bounties {
    private static final Set<String> DIABLE_FACTORIES=Set.of("diable_signal_lost","diable_gulf","diable_virtuous");

    enum Reader {
        MAGICLIB(""),
        EXISTING("This fleet must exist in your save. Each fight copies its current ships and combat readiness."),
        DIABLE_FACTORY("Diable Avionics builds this fleet with its usual ships and officers."),
        DIABLE_DAMNED("Rise of the Damned brings its own ships, officers and paint jobs."),
        DIABLE_CREW("Diable Avionics assigns the captains for this bounty."),
        ADVERSARY("You get Adversary's officers and combat setup without triggering campaign events."),
        ADVERSARY_OFFICERS("The ships get Adversary's officers. Extra changes from the bounty script won't carry over."),
        AFTM_ORDO("This Ordo uses the setup from A Fleet Testing Mod."),
        SCRIPT_SKIPPED("");

        final String description;
        Reader(String description) { this.description=description; }
    }

    private static final Set<String> logged=new HashSet<>();

    static void reset() {
        logged.clear();
        PickRules.reset();
        Adversary.reset();
    }

    static Reader reader(String id,MagicBountySpec spec) {
        if (DIABLE_FACTORIES.contains(id) && Global.getSettings().getModManager().isModEnabled("diableavionics"))
            return Reader.DIABLE_FACTORY;
        if (spec.existing_target_memkey!=null) return Reader.EXISTING;
        String trigger=spec.job_pick_script;
        if (trigger==null || trigger.isBlank()) return Reader.MAGICLIB;
        if (("DAFleetPicked_"+id).equals(trigger) && PickRules.calls("diableavionics",trigger,"DAConfigureBounty",id))
            return Reader.DIABLE_CREW;
        if (PickRules.calls("diableavionics",trigger,"DARiseOfTheDamned",id))
            return Reader.DIABLE_DAMNED;
        if (Adversary.supports(id,trigger))
            return Adversary.officersOnly(id)?Reader.ADVERSARY_OFFICERS:Reader.ADVERSARY;
        if (id.startsWith("afleettestingmod_Ordo_") && PickRules.calls("afleettestingmod",trigger,"AFTMBountyScript",id))
            return Reader.AFTM_ORDO;
        return Reader.SCRIPT_SKIPPED;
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
        MagicBountyLoader.BOUNTIES.forEach((id,spec)->{
            if (!logged.add(id)) return;
            var method=reader(id,spec);
            Global.getLogger(Trials.class).info("The Trials bounty "+id+" -> "+method+
                    (spec.job_pick_script==null?"":" ("+spec.job_pick_script+")") +
                    (spec.existing_target_memkey==null?"":" "+spec.existing_target_memkey));
        });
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
        var method=reader(id,spec);
        boolean existing=method==Reader.EXISTING;
        CampaignFleetAPI source;
        if (existing) {
            source=MagicBountyCoordinator.getExistingTarget(spec.existing_target_memkey);
            if (source==null) throw new IllegalArgumentException("This bounty needs a target that isn't in this save. Pick another fleet or load a save where it's still around.");
        } else {
            source=switch (method) {
                case DIABLE_FACTORY -> Diable.create(id);
                case DIABLE_DAMNED -> Diable.damned(id,spec);
                default -> build(spec);
            };
            if (source==null) throw new IllegalArgumentException("Fleet factory failed for "+id);
            source.inflateIfNeeded();
            switch (method) {
                case DIABLE_CREW -> Diable.applyCrewRule(id,source,spec);
                case ADVERSARY, ADVERSARY_OFFICERS -> Adversary.apply(id,source);
                case AFTM_ORDO -> com.fs.starfarer.api.impl.campaign.procgen.themes.RemnantSeededFleetManager
                        .initRemnantFleetProperties(null,source,false);
            }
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
