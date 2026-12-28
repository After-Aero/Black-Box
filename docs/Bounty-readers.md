# How The Trials reads a fleet

Open **Shift + F9 → MagicBounties** once after loading a save. Search `starsector.log` for `The Trials bounty` and the job ID. Each line gives the reader and, where present, the acceptance trigger. The list includes jobs outside the current search.

Start with [Bounties.java](../src/fleettrials/Bounties.java). The picker, the fleet copier and batch generation use the same `reader` decision. The log describes how The Trials intends to build a fleet. Check the starting roster to see what actually deployed.

## MagicLib

Read `MagicBountyLoader.BOUNTIES` for the jobs loaded by this installation. A job that disappears from MagicLib also disappears from the picker.

| Log entry | Source |
|---|---|
| `MAGICLIB` | MagicLib's captain and fleet builders use the loaded job spec, including presets and fleet scaling. |
| `EXISTING` | Look up `existing_target_memkey` in the save. Copy the current ships, captains and readiness. The fleet must exist. |
| `SCRIPT_SKIPPED` | A trial can use the base fleet. To copy it to the player side, accept the bounty in a test save first. The copier reads the live fleet while it is alive and out of battle. |

[PickRules.java](../src/fleettrials/PickRules.java) looks up `job_pick_script` in the specified mod's `data/campaign/rules.csv`. A match requires one unconditional rule calling the expected command with the same job ID. A second rule on the trigger, another argument or a different command leaves the setup unverified. The Trials never fires the trigger. Rules and officer definitions are read once per save load.

## Adversary

[Adversary.java](../src/fleettrials/Adversary.java) follows the rule `AdversaryBountyPick <job ID>`. Look up that ID in `data/config/modFiles/magicBounty_officers.json`. The next key is the **hull ID**. Preserve the flagship captain. Each matching escort gets a fresh officer or core. Unlisted hulls get no officer. A skill level of zero clears a core's default skill.

* `ADVERSARY_OFFICERS` covers new jobs that follow this format. It leaves the MagicLib commander alone.
* `ADVERSARY` also applies the combat changes listed in `Adversary.setup`. Tranquility's `AdversaryBountyPick.execute` selects these by job ID in 8.0.0. Review it when the mod changes commander skills, station mode, exceptional officers or refits. Event Horizon has an empty officer object. Its officers and refits come from Java.
* A missing or malformed job entry falls back to `SCRIPT_SKIPPED`. A file that cannot be parsed affects every job that needs that file.

The Adversary flags in `settings.tsv` record whether The Trials applied its setup. A campaign fleet borrowed before this flag was saved needs to be copied again to report it.

The Trials skips Second-in-Command presets, campaign movement and quest events. Never call the acceptance command on a test fleet. It looks up the active campaign bounty and can move it.

## Diable Avionics

[Diable.java](../src/fleettrials/Diable.java) calls the installed mod. The Trials carries no copies of its fleet definitions.

| Log entry | Entry point |
|---|---|
| `DIABLE_CREW` | `DAFleetPicked_<id>` calls `DAConfigureBounty <id>`. Use `DAFleetBuilder.configure` with `data/config/fleets/<id>.json`. |
| `DIABLE_DAMNED` | `DARiseOfTheDamned <id>` selects `configureFleet` on a temporary bounty. Diable handles both editions and their paint jobs. |
| `DIABLE_FACTORY` | Signal Lost uses `DiableavionicsGen.createSignalLostFleet`. Gulf uses `DiableGulfBountyFleetFactory.createFleet`. The Last Line uses `LastLineGuardian.spawn` with Subject 71 in a detached system. These three take priority over a save lookup. |

## A Fleet Testing Mod

`AFTM_ORDO` follows `AFTMBountyScript <id>` for `afleettestingmod_Ordo_` jobs. Build the MagicLib fleet and call `RemnantSeededFleetManager.initRemnantFleetProperties`. The number of Ordos can change.

## Navarchy of Tania

These encounters have their own picker category. [Tania.Factories](../src/fleettrials/Tania.java) names the seven reviewed builders. The Trials gives each builder an anchor in a detached system, copies its fleet and strips the quest triggers. A broken builder disables that entry until restart. Check the log for its ID.

Ramirez changes deployment burn. The spies deploy together. Redemption uses the scavenger asteroid field because the original duel field records a campaign defeat. Check battle setup as well as ships when reviewing these encounters.

## Adding another mod

1. Check the job in the log. Compare its preview with the campaign fleet after acceptance. Check the admiral, officers, cores, variants, S-mods and battle rules.
2. Follow the trigger to its command. If the command reads a data file, match its rule with `PickRules.calls` and read the installed file. If it calls a standalone fleet builder, check what the builder writes to the sector before using it.
3. Keep the optional mod's classes inside its reader. Test a new ID, a missing or ambiguous rule, a broken entry and a second fresh copy. Run `./build.sh` with the mod installed and check which integration tests ran.

**Seeker 0.6.6** has six save lookups in `data/config/modFiles/magicBounty_data.json` for Demeter, Nova, Safeguard, Rampage, White Dwarf and Cataclysm. Start with `src/data/scripts/world/SKR_seekerGen.java` if these need to work without the campaign fleets. The generator writes to sector memory.

**Knights of Ludd** still needs a review of its installed version. No dedicated reader has been added for either mod.
