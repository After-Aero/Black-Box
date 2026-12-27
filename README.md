# Fleet Trials 0.3.0

A campaign utility for Starsector 0.98.5a RC10 by After/Aero. Enable Fleet Trials, MagicLib 1.6.4, Detailed Combat Results 6.0.2 and PatchLib 1.1.2 with their dependencies. The special Diable encounters use the local Original Flavor build.

Fleet Trials now runs the admiral and collects the extra combat data itself. Keep AI Fleet Observer and DCR Damage by Target out of the launcher. Leave the original Detailed Combat Results enabled.

## Controls

**Shift + F9** opens the trial menu on the campaign map. In combat it stops the batch. On a Mac keyboard you may also need Fn.

**Shift + F8** hands future campaign battles to the vanilla admiral, including deployment, orders and autopilot. Press again to go back to manual control. The choice is saved per campaign and starts off. It has no effect on a battle in progress. Standalone missions use the admiral. The refit simulator keeps normal controls.

With LunaLib enabled, the Deploy All option under Fleet Trials applies to observed battles outside a batch. It tells the admiral to call in eligible ships as deployment points become available. Normal DP limits still apply. Trials always run under admiral AI and use their own Player Deploy All setting.

## Copy a fleet

1. On the campaign map, press **Shift + F9**. Select a category and a fleet. Choose **Copy this fleet...** on the battle setup screen.
2. Check the ship count, DP, assigned captains and admiral. The preview holds this exact roll.
3. Choose **Use for trials only** or **Replace my campaign fleet...**.

### Trials only

Select the opponent next. Both sides start each round with fresh copies. Regeneration affects only the opponent. Change your side by copying another fleet, choosing **Use campaign fleet again** or closing the dialog. **Export campaign fleet** still reads your campaign ships.

Use this mode for combined fleets. Each group retains its commander for ship stats. The settings file records the player source and ID. Check both sides in `N_fleets.tsv.data` for captains, skill levels, group commanders and loadouts.

### Campaign replacement

Use a test save. Confirm **Replace my fleet and skills** to install refittable copies. Your character takes the lead admiral’s level and skills and occupies their seat if they command a ship in person. An AI core keeps its ship. When the player needs a separate seat, Fleet Trials adds a command shuttle and skips it in trials and exports. Combined fleets share one campaign admiral.

The first replacement stores the original ships, officers, assignments, readiness, level, XP and skills in the campaign. Later replacements keep that backup. **Shift + F9 → Restore original fleet and skills** discards the current test fleet, including new acquisitions and refits. It removes the temporary crew allowance. Inventory transactions, story points and campaign progress are outside the backup. Restore before disabling the mod.

### Custom captains

The preview runs the supported fleet setup first. It copies each ship’s final captain, including core IDs, elite skills, personality and vacant seats. The campaign swap checks assignments after synchronization and rolls back on failure. Diable, Adversary and A Fleet Testing Mod’s four Ordos have dedicated handling. If a different bounty requires an unknown acceptance script, accept it in a test save first. The picker can copy its active fleet without executing the script itself.

Fleet Toolkit and Fleet Copier are optional. Fleet Trials uses its own transfer code. With Toolkit enabled, Fleet Trials protects the copied roster from automatic mothballing over the officer limit.

## Export current fleet

1. Close the refit or fleet screen and press **Shift + F9** on the campaign map. Choose **Export current fleet**. The exporter reads live fittings, including unsaved edits. Mothballed ships and standalone fighter wings are skipped.
2. Enter a fleet name. **Variants only** exports a separate fit for each active ship and its modules. **Fleet + officers** also records the captains and the player’s skills and builds the Diable files.
3. If the player has no ship, select a vacant flagship for the boss copy or **Original roster only**. The player remains the admiral. The campaign fleet and the original roster keep their existing assignments.
4. Send the single file in `saves/common/FleetTrials/Exports/` to the fleet author. To get individual files, open `Unpack Fleet.html` in this mod's folder, drop the `.data` file onto the page and click **Download ZIP**. It works offline.

The full ZIP contains `Source/` with individual variants and `officers.json`. `Handcrafted/` contains shared variants, the fleet JSON, a MagicBounty roster fragment, its acceptance row and `For the coder.txt`. Review the additional content listed there before installing anything. The roster fragment still needs contract terms and a location. The exporter leaves all installed mod files alone.

For tools, the export is UTF-8 JSON with `format` set to `fleet-trials-1`. Each `files` entry maps a relative path to a JSON object or a text string. Starsector limits common files to 1 MB. Split unusually large fleets into smaller groups if needed.

## First run

1. Restart Starsector with Fleet Trials enabled. Use a separate test save for initial validation.
2. Close other dialogs on the campaign map and press **Shift + F9**.
3. Choose a category. Under MagicBounties, search for **Signal Lost** or **The Answer**, then select the bounty. Search also matches fleet names, bounty IDs and fleet faction IDs. Hover an entry to see its ID.
4. Choose **2 battles** for a first check. Leave the enemy fleet fixed, objectives randomized and speed at 2x. Start the batch.
5. Check that the second battle starts automatically and that both rows per fight appear in the run log. The campaign should return to the same fleet, CR, supplies, time and bounty state. Check both DCR files before committing to a long batch.

Shift + F9 during combat ends the current test and stops the batch. An interrupted fight does not count in the win rate. You can also stop in the three-second interval between battles. Keep Starsector running and the computer awake. A game menu or a third-party modal dialog can still block progress. The test controller unpauses ordinary tactical pauses. The timeout is 45 minutes of simulated combat per battle. A timeout or export failure stops the batch.

## Speed and background operation

The speed menu offers 1x, 2x, 4x, 6x, 8x and 10x. Choose **Higher speeds** for 12x, 15x, 20x or 30x. The default is 2x. Reopening the menu shows the page with your current setting.

RC10 runs the selected number of simulation steps per rendered frame with the normal combat clock. Higher settings can lower the frame rate and make controls slower to respond. Compare the **Effective speed** column in the run log across similar battles. For a whole batch, divide total simulated seconds by total wall seconds, counting each fight once.

While a batch is active, Fleet Trials temporarily sets `idleWhileWindowNotVisible` to false so the campaign dialog can count down after you switch windows. The countdown uses elapsed time. The mod restores the original idle, step and combat speed settings at the end of the batch, including stops and handled errors. No settings file is edited. macOS can still put the machine to sleep or throttle a background app.

## What changes between rounds

The tester snapshots the fleet loaded in the campaign when you start. It copies variants, modules, weapon groups, wings, officers, commander skills, hull fraction, mothball state and base CR into new fleets. No ships are transferred. Generated opponents start at max CR. An existing target keeps its saved condition. The trial uses the current campaign location for terrain and the current battle size. Each round gets a new map seed. Normal size thresholds and encounter overrides still apply when objectives are enabled.

Fixed mode reuses the initial roster and officers. Regenerate runs the fleet builder again, so reinforcements, officers and flagships may change. A fully scripted roster can still be identical. Player Deploy All applies to the copied player fleet only. Enemy deployment follows its encounter settings. No global LunaLib override is saved. The speed controller compensates for SpeedUp 1.3's active multiplier.

## Opponents and limits

The 35 presets are generated for the trial. A fixed batch keeps the first roll. These are combat setups, so there is no need to find or unlock a fleet in the campaign.

| Category | Options |
| --- | --- |
| Threat | Isolated Fabricator, First Strike, reinforced First Strike, Second Strike, Third Strike, heavy and maximum escorts, and a custom three-Fabricator maximum escort |
| Shrouded Dwellers | All five strengths from juvenile to extreme. The enemy deploys together and objectives are disabled. |
| Remnants | 48, 96, 160, 192, 288 or 384 fleet points, plus two, three or ten independent 192 FP Ordos |
| Faction defense fleets | Core Worlds Armada, All-League Aegis, Capital Assurance Reserve, Armada of the Ecumene, Oxana Hyder and Horacio Caden |
| Faction armadas and patrols | Pirates, Luddic Path, independent mercenaries, Knights of Ludd and double heavy patrols for the Hegemony, Tri-Tachyon and Persean League |

The defense presets follow RC10's fleet generation recipes. The Knights preset uses Church warships with a warship-focused doctrine. The combined fleets keep separate commanders for ship stats. The ten-Ordo option rolls 1,920 fleet points of generation budget across ten fleets. Battle size still limits simultaneous deployment. Surplus ships wait in reserve.

The menu lists the loaded MagicBounties registry independently of the offers at a particular bar. Disabled or culled jobs are unavailable. Standard jobs use MagicLib's captain and fleet builders with their specified scaling and reinforcement settings. Third-party jobs pointing to existing targets require that fleet to exist in the save. An absent target stops setup with its memory key.

The Answer, The Last Line, Gulf and the two Rise of the Damned versions use the current Diable factories or officer setup. The Last Line uses the authored roster. The Answer has a trial-only lethal-hit exit because its campaign jump requires a real player battle.

Fleet Trials recognizes new fixed-roster Diable jobs using the `DAFleetPicked_<job ID>` trigger. Each trial applies the campaign crew rule to a disposable fleet, without accepting the contract. Quest fleets such as Gulf Part II still need a separate trial entry and any scripted combat events.

Fleet Trials supports the 28 bounties in Adversary 8.0.0. When Adversary is enabled, the trial reads its officer definitions and applies the commander changes, AI cores, station mode and Event Horizon refits used in combat. Ships without a matching officer profile lose their generated captain. The flagship keeps its commander. Second-in-Command presets and campaign relocation are omitted.

Older trials used generated officers. Keep those results separate when comparing balance. In a new Missiles O’Plenty fleet file, all 29 escorts should have level 6 officers with elite Missile Specialization.

Trials skips job acceptance, campaign engagement resolution, rewards, post-battle salvage and quest scripts. It does not create an active bounty. Modded scripts that require a real campaign battle, check player identity, store special data on campaign objects or modify the sector directly can behave differently. The copies do not reproduce arbitrary mod state or crew shortages. Starsector runs every battle in its combat engine.

## Reports

DCR writes each completed battle under `saves/common/DetailedCombatResults/`. The batch does not add combat intel or save reports to the campaign. Fleet Trials writes tab-separated files under `saves/common/FleetTrials/<timestamp>/`. Starsector normally appends `.data` to the batch files. If directory creation fails look for the matching `FleetTrials_<timestamp>_` prefix directly in `saves/common/`.

- **settings** records the opponent, batch settings and battle size. The **Adversary setup** column shows whether the custom setup ran on the first enemy roster.
- **runs** has a row per side for each fight. The outcome is always from the player's perspective. Each row lists the DCR export, map seed and actual objectives. Effective speed divides simulated seconds by elapsed time from battle launch through return to the dialog, including loading and excluding the three-second interval. Use the run number to join the ship and fleet files. Interrupted rounds get one marker row.
- **summary** totals completed fights by side. Hull damage per deployed minute uses the sum of individual ship time. Mean airborne is direct micromissile seconds divided by total fight time, excluding Thrush splits. EMP disables include confirmed EMP-only events against ships. A missing counter contributes zero. The summary uses the same combat rows as the DCR export.
- **weapons** groups by side, firing class and weapon. Ship armor, hull, shields and EMP stay separate. Fighter hull and missile interceptions have their own columns. Totals include hostile collision and explosion rows if DCR reports them.
- **N_fleets** records starting loadouts, officers and fleet groups. Ship IDs are unique to each test. Match by ID inside a run and by name and loadout across runs.
- **N_ships** records individual ship results and deployed seconds sampled at roughly quarter-second intervals. Emergency jumps count as retreats. Ships reported as lost by the game have their own disabled and destroyed counts.

The batch summary is rewritten after each successful export. If DCR rejects an oversized single export, Fleet Trials splits the formatted report at row boundaries in the batch folder. Join the numbered parts in order, retaining every line. Large fleet manifests use the same convention. A stopped batch does not resume automatically.

## Detailed Combat Results

The extra damage columns also work in ordinary DCR reports. The summary separates damage to ships from damage to fighters, including fighter-sized drones. The weapon table can show damage to fighters even when another weapon landed the killing blow.

Micromissile totals count direct launches from small launchers, Maelstrom arrays and Coanda clusters. Each projectile in a burst counts once. Thrush splits have their own rows. Choose one scope when adding up a TSV. The same missile appears in the ship, hull and fleet breakdowns. Mean airborne covers the whole map during unpaused combat.

The EMP breakdown stays in the TSV. It records applied EMP, so adding it to the regular weapon totals would count it twice. A piercing arc that starts on its target checks shield coverage at its origin. An exposed hit can still strike armor. Beam contact uses the physical damage recorded for that hit. Unknown means the contact could not be established.

A disable counts when a working weapon or engine loses its last hitpoint and is confirmed disabled within half a combat second. EMP-only hits and hits with physical damage have separate columns. A repaired component can be disabled again. Killing blows, ambiguous nested hits and components already offline are skipped.

Keep the `DCR_Micros_` and `DCR_EMP_` files in `saves/common/DetailedCombatResults/` or `saves/common/`. They're keyed by combat ID and let DCR reopen old results. An export that would exceed DCR's size limit can omit those sections. Try exporting fewer battles at a time.

## Build

Run `./build.sh` with the RC10 dependencies installed. The build compiles for Java 17 and checks the new jar against PatchLib and DCR before installing it. On macOS the tests use JDK 17 when available. Set `TEST_JAVA` to the Java 17 executable on other setups if the local JVM rejects RC10's obfuscated class names. LunaLib supplies the optional settings API at compile time.

For the December 24 comparison, run `./build.sh ../../saves/common/DetailedCombatResults` if you have the two files for combat `40eeeff5`. The tests use simulated campaign objects and write their report data to memory.
