<p align="center">
  <img src=".github/Fleet-Trials-Logo.png" alt="The Trials logo, a penguin wearing a headset and carrying tools" width="320">
<p align="center">
  https://youtu.be/B9MR9TofnKw
</p>


# The Trials

**The mother of all balance testing and fleet design tools.**

If you stumbled onto this, you're one of the chosen ones. I'm not sharing this mod anywhere. It'll be our little secret. I always wanted to have a little secret. There's only one rule, don't talk about The Trials. Just tell me these are trying times 🐧. That's how i'll now you know.

Maybe you want to find out how your faction fares against the vanilla roster.<br>
Maybe you're trying to balance a particularly nasty boss fleet.<br>
Maybe you've spent three days arguing with yourself over whether a destroyer needs another five vents.<br>
Maybe you've put together a fleet in your campaign save and you'd like to turn it into a unique encounter for your mod.<br>
Maybe you just want to drown yourself in an absolutely unreasonable amount of combat data.

**Good news. So did I.**

The Trials lets you pit your campaign fleet against *any* bounty or a vanilla fleet you can choose from a *gigantic list* and leave both sides to Starsector's Admiral AI.<br>
Once. Fifty times. **A MORBILLION TIMES.**

**After every completed fight, The Trials exports an [enhanced Detailed Combat Results (DCR) report](#what-the-trials-adds-to-dcr) and automatically [updates the totals for the whole batch](#comparing-a-whole-batch).**

Want the other fellow's ships? Copy his fleet, refit it in the campaign and export the lot, officers included, so you can craft your own boss battles. Let the unwashed masses copy their variants like medieval scribes at candle light. Pathethic :)

**You get the extra DCR stats in ordinary campaign battles too.**

Want to measure missile saturation? You can count every Diable micromissile launched and see the average and peak numbers in flight. (I did build this for Diable OF, after all.)

EMP weapons also get some much-needed attention. You can see how much EMP each one put through shields and how often it knocked out enemy weapons and engines.

Against fighters, the kill counter only cares who got the last shot. Now you can see how much damage each weapon actually did.

Remember those five vents? Run 100 fights with them and 100 without. You get **200 individual reports**, but you only need to open **two batch summaries** to compare win rates, ship losses and damage dealt.

### My job is to give you *extremely high-quality* data. What you do with it is between you and your design philosophy.

The Trials lets you do *A LOT* of things. Keep reading bozoids.

## What you need

The Trials [0.5.0](Changelog.txt) runs on **Starsector 0.98.5a RC10**. Put the mod folder in `mods` and enable it in the launcher along with **MagicLib**, **Detailed Combat Results**, **PatchLib** and **LazyLib**. MagicLib and Detailed Combat Results both need LazyLib.

**Shift + F8** toggles the Admiral AI in ordinary campaign battles. You only need **LunaLib** if you want to enable **Deploy All** for those battles. You'll find it under **The Trials** in LunaLib's settings.

Coming from 0.4.0 or earlier? Install 0.5.0 manually. TriOS and LunaLib can then check for future updates.

If you want to fight a bounty from another mod, you'll need that mod too.

## Pick a fight

On the campaign map, close any open menus and press **Shift + F9**.

1. Pick an opponent. Try **Remnants → Ordo**. If you're feeling particularly confident, there's an option for ten.
2. Choose how many battles to run, anywhere from 1 to 500. The default is 10 at 2× speed.
3. Hit **Start**. The AI handles deployment, orders and piloting. The next fight starts three seconds after the last report lands.

Each fight starts with fresh copies of both fleets. Your ships bring their current fits, officers, hull damage and combat readiness. Losses stay in the trial. You don't accept a contract, earn a bounty or get to keep the wrecks.

Press **Shift + F9** during a fight to stop the batch and discard that fight. **Stop here** between fights keeps the last result. Completed reports are already on disk.

### Review a fight in game

Close the picker, press **E** and select **The Trials**. The list shows your 20 most recent completed fights across batches, newest first. Pick a run to open its full DCR report. Each entry shows the opponent, run number, outcome and combat time.

Trial reports stay out of DCR's **Combat** history and **L** statistics. You can save and keep reviewing reports. Loading a save clears the list. Every completed fight still gets a TSV export, even in a 500-fight batch.

### Getting a useful comparison

**Fixed for batch** keeps the same enemy ships and captains for every fight in that batch. **Regenerate each battle** rolls the enemy fleet again. A hand-built fleet may come out exactly the same. Your side stays fixed either way.

Each fight gets a new map seed. Turn **Objectives** off if you want to see how much of a difference those capture orders made. Shrouded Dwellers always fight without objectives. **Player Deploy All** tells your admiral to send in reinforcements as deployment points free up. The usual DP limit still applies.

**Speed** sets how many combat steps the game runs per frame. Selecting 30× doesn't mean you'll finish thirty times faster. Check **Effective speed** in the run log. You can switch windows while the batch runs, provided your computer stays awake.

### Askonia quest fleets

Open **Shift + F9 → Faction armadas and patrols** and search for **Askonia**. Both the Executive Armada and the Mercenary Force have level 15 commanders. You can fight or copy them at any point in the campaign.

The standard Executive Armada uses Advanced variants. **Executive Armada - Upgraded** has a Restricted Radiant, one Classified Aurora and one Restricted Aurora. Both presets roll the frigates and civilian ships as usual, regardless of what you've sold in the campaign.

### International Bounty Board

With **Ship/Weapon Pack** and its **Enable IBB** setting on, open **Shift + F9 → IBB**. Search by captain or flagship to fight or copy a fleet. You can pick bounties you've already beaten or haven't seen yet. The list only includes encounters supported by your enabled mods.

Ship/Weapon Pack builds the fleet without posting or accepting a bounty. Your progress on the board stays the same.

### Navarchy of Tania

With I Spectros I’s **Navarchy of Tania** enabled, pick **Shift + F9 → Navarchy of Tania** to fight or copy seven fleets, including Carina Sentinel, The Montressor Fleet and Redemption. The Trials asks your installed copy of Tania for the ships and officers. You can leave the quests alone.

Redemption uses the Dark Scavenger asteroid field. The original field can count a lost ship as a failed quest in your save.

If a Tania update breaks one of the fleet builders, The Trials hides that encounter until you restart. Check `starsector.log` for the fleet ID.

## Borrow somebody else's fleet

Pick a fleet and select **Copy this fleet...**. Check the ship count, DP, captains, AI cores and commander in the preview.

**Use for trials only** puts that exact fleet on your side. Pick an opponent next. You can pit two bounties against each other this way. Close the menu or choose **Use campaign fleet again** to go back. Combined fleets keep their separate commanders in trials.

**Replace my campaign fleet...** lets you refit and export the ships. **Use a test save.** Confirming **Replace my fleet and skills** changes your ships, officers, level, XP and skills. You take the lead admiral's build. If the fleet has no admiral, your skills are cleared. An AI core keeps its ship, so you may find yourself in a command shuttle.

The first swap backs up your original fleet and character build. Further swaps keep that first backup. **Shift + F9 → Restore original fleet and skills** discards the test fleet, including any new ships and refits. Save or export anything you want to keep first. Restoring leaves purchases, story points and campaign progress alone. Restore before disabling The Trials.

### A word about bounties

**MagicBounties** lists the jobs loaded by MagicLib. Search by name, faction or ID. Some jobs need a target that already exists in your save.

Some mods assign officers or refit ships when you accept a bounty. The Trials reproduces those changes for supported jobs in Diable Avionics Original Flavor and Adversary, for instance. It skips unfamiliar scripts, so the fleet you fight may differ from the one you'd meet in the campaign.

## Save or export a fleet

Choose **Shift + F9 → Save or export fleet** and give it a name. All four buttons use your campaign fleet, even when you've picked a different one for trials. Mothballed ships and command shuttles stay behind.

- **Variants only** gives you a `.variant` file for each ship and each of its modules.
- **Save fleet** adds your lineup to **Shift + F9 → Saved fleets** across campaigns. No unpacking required.
- **Diable export** prepares a boss encounter. If you're in a shuttle, pick a ship with a vacant seat for the admiral. Your campaign fleet stays as it is.
- **Fleet + officers** gives you the variants and `Source/officers.json` with captain assignments, your officers' skills and your own. You're the admiral even if you're sitting in a shuttle.

### Saved fleets

Save your fleet, refit it and save it again. If you reuse the name, you keep both versions. Pick the first version under **Saved fleets → Copy this fleet... → Use for trials only**. Pick the second as your opponent. Now you can settle the five vents argument without leaving the game.

Each battle starts with the loadouts, captains, AI cores, hull damage and combat readiness you saved. To refit an old lineup, use **Copy this fleet... → Replace my campaign fleet...** on a test save. You'll need the mods that supply the ships, equipment and skills.

To share a fleet, send its `.data` file from `saves/common/FleetTrials/Fleets/`. Leave `index.data` alone. Put a fleet someone sent you in the same folder and enter its filename under **Saved fleets → Import by filename...**.

### Exporting files for a mod

The three export options each write a single `.data` file to `saves/common/FleetTrials/Exports/`. Open [Unpack Fleet.html](Unpack%20Fleet.html) from the mod folder, drop the file onto the page and click **Download ZIP**. It works offline.

**Diable export** also includes `Handcrafted/` with the Diable fleet definition (This is my mod after all), shared variants and MagicBounty files. The `ships` list pairs each escort with its captain. If you change the number of ships after export, update `fleet_preset_ships` in the bounty file too. Leave the flagship out of that count. You'll still need to write the contract and choose a location.

## What The Trials adds to DCR

**In game**, the combat summary separates damage to ships from damage to fighters for both fleets. The weapon table puts **Ship dmg** and **Fighter dmg** alongside the kill counts. Both damage columns include shields, armor and hull.

**In the exported TSV**, look in `saves/common/DetailedCombatResults/` for the individual fight.

- **Damage** — Filter **Target Ship** to **Fighters**. Each row gives one ship's damage with one weapon against all enemy fighters combined, with separate columns for shields, armor and hull. Fighter-sized drones count too.
- **EMP damage by target** — See how much EMP each weapon dealt to each target and how many times it disabled weapons or engines. **Through shield** marks a piercing arc. **Exposed** can still mean a hit on armor. Separate columns show disables from EMP alone and from hits that also dealt physical damage.
- **Micromissile launches** — For Diable micromissiles, check how many went up, how many were in flight on average and how many were airborne at once at the busiest point. Use the **Fleet** rows for totals. The ship and hull rows break down those same launches. Thrush splits have their own entries.

## Comparing a whole batch

Open `saves/common/FleetTrials/` and find your batch by timestamp. Start with `summary.tsv.data`. These are tab-separated text files. If your spreadsheet asks for a delimiter, pick **Tab**.

| File | What to look for |
| --- | --- |
| `summary` | Win rate, ships lost, damage and EMP-only disables for each side across the batch. |
| `runs` | Two rows per completed battle. Both show the outcome from your side's perspective, the objectives, actual speed and the name of the detailed report. |
| `settings` | Which fleets fought, battle size and the options you picked. |
| `1_fleets` | The ships, weapons, officers and skills that went into fight 1. |
| `1_ships` | How long each ship was on the field, what it did and whether it came home. |
| `weapons` | Damage and interceptions by side, ship class and weapon across the batch. |

A destroyer that spent half the fight in reserve had half the time to shoot. Check **Deployed seconds** before condemning the poor thing. The batch files count only hull damage under **Fighter hull**. For the full picture, check the shield and armor columns in the individual DCR export.

## Watch an ordinary battle

Press **Shift + F8** on the campaign map to hand future battles to the Admiral AI. Press it again to take command back for the next fight. The AI starts switched off. Each save remembers your choice. These are real campaign battles. Anything you lose stays lost.

The Trials always use the Admiral AI. The refit simulator remains unaffected.

## License

Copyright © 2026 After/Aero. All rights reserved.

The Trials is free for personal, non-commercial use. You can publish your own fleet designs and test results, and share links to this repo, its [releases](https://github.com/After-Aero/The-Trials/releases) and the official downloads.

Making a submod or a compatibility patch? Go ahead. You can publish it and list The Trials as a required or optional dependency for your own non-commercial mod. Ship your own files and point players to the [official download](https://github.com/After-Aero/The-Trials/releases/latest).

The Trials is a mod for modders. It isn't publicly advertised and is only distributed through this repository. Making it a hard dependency for a publicly released mod might be ill-advised. Optional integration is probably the way to go.

If you’d like to share the files themselves, edit its files or use its code in another project, please get my written permission first. See the [full license](LICENSE).

#### **Only [pass the link along](https://github.com/After-Aero/The-Trials) to those you deem worthy of the penguin. :)**
