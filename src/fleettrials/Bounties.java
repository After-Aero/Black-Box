package fleettrials;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.impl.campaign.ids.*;
import org.magiclib.bounty.*;
import org.magiclib.util.*;
import java.util.*;

final class Bounties {
    static final String GULF_II="diable_gulf_part2";
    private static final Set<String> DIABLE_FACTORIES=Set.of("diable_signal_lost","diable_gulf","diable_virtuous");

    enum Reader {
        MAGICLIB(""),
        EXISTING("This fleet must exist in your save. Each fight copies its current ships and combat readiness."),
        SEEKER("Seeker's target fleet and its own escorts. Nearby patrols stay out of the fight. No campaign progress needed."),
        DIABLE_FACTORY("Diable Avionics builds this fleet with its usual ships and officers."),
        GULF_PART_TWO("The First Relay jumps in after 30 seconds when you fight this fleet. Copying it gives you the escorts only."),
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
        if (GULF_II.equals(id) && spec==null && Diable.hasGulfII()) return Reader.GULF_PART_TWO;
        if (Seeker.target(id,spec)!=null) return Reader.SEEKER;
        Objects.requireNonNull(spec,"Bounty no longer loaded");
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
        if (GULF_II.equals(id) && spec==null) return "Gulf Part 2 / First Relay";
        var boss=Seeker.target(id,spec);
        if (boss!=null) return "Seeker / "+boss.name+(spec==null || spec.job_name==null?"":" / "+spec.job_name);
        String job=Objects.toString(spec.job_name,id);
        String fleet=switch (id) {
            case "diable_virtuous" -> "The Last Line";
            case "diable_gulf" -> "Gulf";
            default -> spec.fleet_name;
        };
        return fleet==null || fleet.isBlank() || job.equals(fleet) ? job : job+" / "+fleet;
    }
    static List<String> find(String query) {
        var mods=Global.getSettings().getModManager();
        var ids=new HashSet<String>();
        MagicBountyLoader.BOUNTIES.forEach((id,spec)->{
            var source=spec.source_mod_id;
            if (source==null || source.isBlank() || mods.isModEnabled(source)) ids.add(id);
        });
        if (Diable.hasGulfII()) ids.add(GULF_II);
        // MagicLib can skip jobs whose keys already exist in the save, including Nova and Demeter.
        if (Seeker.enabled()) for (var boss:Seeker.values()) ids.add(boss.id);
        for (String id:ids) {
            if (!logged.add(id)) continue;
            var spec=MagicBountyLoader.BOUNTIES.get(id);
            Global.getLogger(Trials.class).info("The Trials bounty "+id+" -> "+reader(id,spec)+
                    (spec==null || spec.job_pick_script==null?"":" ("+spec.job_pick_script+")") +
                    (spec==null || spec.existing_target_memkey==null?"":" "+spec.existing_target_memkey));
        }
        var q=query.strip().toLowerCase(Locale.ROOT);
        return ids.stream().filter(id -> {
            if (q.isEmpty()) return true;
            var spec=MagicBountyLoader.BOUNTIES.get(id);
            String source=source(id);
            var mod=source.isEmpty()?null:mods.getModSpec(source);
            return (label(id)+" "+id+" "+(spec==null?"":spec.fleet_faction)+" "+source+" "+(mod==null?"":mod.getName()))
                    .toLowerCase(Locale.ROOT).contains(q);
        }).sorted(Comparator.comparingInt(Bounties::priority)
                .thenComparing(Bounties::label,String.CASE_INSENSITIVE_ORDER).thenComparing(id->id)).toList();
    }

    private static String source(String id) {
        if (GULF_II.equals(id)) return "diableavionics";
        var spec=MagicBountyLoader.BOUNTIES.get(id);
        return spec==null?"SEEKER":Objects.toString(spec.source_mod_id,"");
    }

    private static int priority(String id) {
        return switch (source(id)) {
            case "diableavionics" -> 0;
            case "NSP", Kol.MOD -> 2;
            default -> 1;
        };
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
        var spec=MagicBountyLoader.BOUNTIES.get(id);
        var method=reader(id,spec);
        boolean existing=method==Reader.EXISTING;
        CampaignFleetAPI source;
        if (existing) {
            source=MagicBountyCoordinator.getExistingTarget(spec.existing_target_memkey);
            if (source==null) throw new IllegalArgumentException("This bounty needs a target that isn't in this save. Pick another fleet or load a save where it's still around.");
        } else {
            source=switch (method) {
                case SEEKER -> Seeker.target(id,spec).create();
                case GULF_PART_TWO -> Diable.gulfII();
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
        if (method!=Reader.GULF_PART_TWO) {
            copy.addTag(MagicBountyLoader.BOUNTY_FLEET_TAG);
            copy.addTag(id);
        }
        if (spec!=null && method!=Reader.SEEKER) {
            var memory=copy.getMemoryWithoutUpdate();
            if (spec.existing_target_memkey!=null) memory.set(spec.existing_target_memkey,true);
            if (spec.job_memKey!=null) memory.set(spec.job_memKey,true);
            if (spec.fleet_memory_flags!=null) for (String flag:spec.fleet_memory_flags)
                memory.set(flag.startsWith("$") ? flag : "$"+flag,true);
            if (spec.fleet_no_retreat) memory.set(MemFlags.FLEET_FIGHT_TO_THE_LAST,true);
        }
        if (!existing) for (var ship:copy.getFleetData().getMembersListCopy())
            ship.getRepairTracker().setCR(ship.getRepairTracker().getMaxCR());
        return copy;
    }
}
