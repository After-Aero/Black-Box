<p align="center">
  <a href="https://youtu.be/p4xjskbpdSk">
    <img src="https://i.ytimg.com/vi/p4xjskbpdSk/maxresdefault.jpg" alt="Watch the Black Box preview on YouTube" width="640"><br>
    ▶ Watch/See/Misunderstand
  </a>
</p>

# Black Box

**Mother/Amplifier/Void of all balance testing and fleet design tools/objects/constructs.**

*< Builder/Modder/Designer? Lucky you.*<br>
*You have been cleared to conduct/undergo/partake. >* ◼️

You want to find out how your faction/weapon/ship/fleet fares against the vanilla/any roster?<br>
You're trying to balance a particularly nasty boss fleet?<br>
You've spent three days arguing with yourself over whether a destroyer needs another five vents?<br>
You've put together a fleet in your campaign save and you'd like to turn it into a unique encounter for your mod?<br>
You just want to drown yourself in an absolutely unreasonable amount of the highest quality, most repeatable combat data?

**Good news. So did I. And then, I met the Object/Construct.**

Black Box lets you pit your campaign fleet against *any* bounty or a vanilla fleet you can choose from a *gigantic list* and leave both sides to Starsector's Admiral AI.<br>
Once/Fifty/Five Hundred/*Unknown* times.

**After every completed fight, Black Box exports an [enhanced Detailed Combat Results (DCR) report](#what-black-box-adds-to-dcr) and automatically [updates the totals for the whole batch](#comparing-a-whole-batch).**

Want the other fleet/enemy/Partner’s ships? Copy his fleet, refit it in the campaign and export the lot, officers included, so you can craft your own boss battles/encounters/surprises. *< Unknowers copy their variants like non-transient/fixed entities. Pathetic/Funny. >*

**Black Box also contains an add-on to DCR, tuned for our automated data collection, but you get the extra DCR stats in ordinary campaign battles too.** *< Surprise/Elation/Despair >*

Want to measure missile saturation? You can count every Diable micromissile launched and see the average and peak numbers in flight.<br>
*< author/again/predictable… >*

EMP weapons also get some much-needed attention. You can see how much EMP each one put through shields and how often it knocked out enemy weapons and engines.

Against fighters, the kill counter only cares who got the last shot. Now you can see how much damage each weapon actually did.

Remember those five vents? Run 100 fights with them and 100 without. You get **200 individual reports**, but you only need to open **two batch summaries** to compare win rates, ship losses and damage dealt.

### My job is to give you *extremely high-quality* data. What you do with it is strictly between you, your design philosophy and the Object/Trial/Container.

Black Box lets you do ***A LOT*** of things.

*< You must keep reading/endure. Turning back is not permitted/possible. >*

## What you need

> **As of 0.7.0, batch reports and fleet exports no longer use `.data`.** Open `summary.tsv` in your spreadsheet. Fleet exports give you a folder of `.variant`, `.json` and `.csv` files. No renaming or unpacking.<br>
*< The Friend/Handler/Overseer provides >*
>
> **Save fleet** still gives you one `.data` file to share.

Black Box runs on **Starsector 0.98.5a RC10**. Put the mod folder in `mods` and enable it in the launcher along with **MagicLib**, **Detailed Combat Results**, **PatchLib** and **LazyLib**. MagicLib and Detailed Combat Results both need LazyLib.

**Shift + F8** toggles the Admiral AI in ordinary campaign battles. You only need **LunaLib** if you want to enable **Deploy All** for those battles. You'll find it under **Black Box** in LunaLib's settings.

**Updating?** Restore any borrowed campaign fleets first. If you still need to unpack old `.data` files in `Exports/`, use `Unpack Fleet.html` from [0.6.0](https://github.com/After-Aero/Black-Box/releases/tag/v0.6.0). Replace the old mod folder and enable Black Box in the launcher.

Saved fleets from 0.6.0 stay where they are. Coming from 0.5.0? Move your old `Fleets` folder, including `index.data`, into `saves/common/Black Box/`. [Changelog](Changelog.txt)

Depending on your mod list, you can also test your fleet against unique encounters from other mods.

## Pick a fight

On the campaign map, close any open menus and press **Shift + F9**.

1. Pick an opponent. Try **Remnants → Ordo**. If you're feeling particularly confident, there's an option for ten.
2. Choose how many battles to run, anywhere from 1 to 500. The default is 10 at 2× speed.
3. Hit **Start**. The AI handles deployment, orders and piloting. The next fight starts three seconds after the last report lands.

Each fight starts with fresh copies of both fleets. Your ships bring their current fits, officers, hull damage and combat readiness. Losses stay in the simulation. You don't accept a contract, earn a bounty or get to keep the wrecks.

Press **Shift + F9** during a fight to stop the batch and discard that fight. **Stop here** between fights keeps the last result. Completed reports are already on disk.

### Review a fight in game

Close the picker, press **E** and select **Black Box**. The list shows your 20 most recent completed fights across batches, newest first. Pick a run to open its full DCR report. Each entry shows the opponent, run number, outcome and combat time.

Simulation reports stay out of DCR's **Combat** history and **L** statistics. You can save and keep reviewing reports. Loading a save clears the list. Every completed fight still gets a TSV export, even in a 500-fight batch.

### Getting a useful comparison

**Fixed for batch** keeps the same enemy ships and captains for every fight in that batch. **Regenerate each battle** rolls the enemy fleet again. A hand-built fleet may come out exactly the same. Your side stays fixed either way.

Under **Objectives**, choose **Random layout**, **Off** or a fixed layout. Hover to preview it. Comparing refits? Pick the same layout for both batches. The capture points stay put while terrain can still vary.

**Player Deploy All** tells your admiral to send in reinforcements as deployment points free up. The usual DP limit still applies.

**Speed** sets how many combat steps the game runs per frame. Selecting 30× doesn't mean you'll finish thirty times faster. Check **Effective speed** in `runs.tsv`. You can switch windows while the batch runs, provided your computer stays awake.

## Borrow somebody else's fleet

Pick a fleet and select **Copy this fleet...**. Check the ship count, DP, captains, AI cores and commander in the preview.

**Use for simulations only** puts that exact fleet on your side. Pick an opponent next. You can pit two bounties against each other this way. Close the menu or choose **Use campaign fleet again** to go back. Combined fleets keep their separate commanders in simulations.

**Replace my campaign fleet...** lets you refit and export the ships. **Use a test save.** Confirming **Replace my fleet and skills** changes your ships, officers, level, XP and skills. You take the lead admiral's build. If the fleet has no admiral, your skills are cleared. An AI core keeps its ship, so you may find yourself in a command shuttle.

The first swap backs up your original fleet and character build. Further swaps keep that first backup. **Shift + F9 → Restore original fleet and skills** discards the test fleet, including any new ships and refits. Save or export anything you want to keep first. Restoring leaves purchases, story points and campaign progress alone. Restore before disabling Black Box.

### A word about bounties

**MagicBounties** lists the jobs loaded by MagicLib. Search by mod, name, faction or ID. Some jobs need a target that already exists in your save.

Some mods assign officers or refit ships when you accept a bounty. Black Box reproduces those changes for supported jobs. It skips unfamiliar scripts, so the fleet you fight may differ from the one you'd meet in the campaign.

## Save or export a fleet

Choose **Shift + F9 → Save or export fleet** and give it a name. All four buttons use your campaign fleet, even when you've picked a different one for simulations. Mothballed ships and command shuttles stay behind.

- **Variants only** gives you a `.variant` file for each ship and each of its modules.
- **Save fleet** adds your lineup to **Shift + F9 → Saved fleets** across campaigns.
- **Fleet + officers** gives you the variants and `Source/officers.json` with captain assignments, your officers' skills and your own. You're the admiral even if you're sitting in a shuttle.
- **Diable export** *< For the author/pencil/slave. >*

### Saved fleets

Save your fleet, refit it and save it again. If you reuse the name, you keep both versions. Pick the first version under **Saved fleets → Copy this fleet... → Use for simulations only**. Pick the second as your opponent. Now you can settle the five vents argument without leaving the game.

Each battle starts with the loadouts, captains, AI cores, hull damage and combat readiness you saved. To refit an old lineup, use **Copy this fleet... → Replace my campaign fleet...** on a test save. You'll need the mods that supply the ships, equipment and skills.

To share a fleet, send its `.data` file from `saves/common/Black Box/Fleets/`. Leave `index.data` alone. Put a fleet someone sent you in the same folder and enter its filename under **Saved fleets → Import by filename...**.

### Exporting files for a mod

Each export gets its own folder in `saves/common/Black Box/Exports/`. The `.variant`, `.json` and `.csv` files are ready to use.

## What Black Box adds to DCR

**In game**, the combat summary separates damage to ships from damage to fighters for both fleets. The weapon table puts **Ship dmg** and **Fighter dmg** alongside the kill counts. Both damage columns include shields, armor and hull.

You'll find a `.tsv` file for each fight in `saves/common/DetailedCombatResults/`.

In **Damage**, filter **Target Ship** to **Fighters**. Each row totals the damage one ship dealt with one weapon to enemy fighters and fighter-sized drones. Shields, armor and hull have separate columns.

**EMP damage by target** shows how much EMP each weapon dealt to each target. For weapon and engine disables, **EMP only** means the hit dealt no physical damage. **Mixed** means it did. **Through shield** marks a piercing arc. An **Exposed** hit can still land on armor.

In **Micromissile launches**, filter **Scope** to **Fleet** for Diable's direct launcher totals. **Mean airborne** and **Peak airborne** tell you how many missiles were in flight at once. The **Ship** and **Hull** rows count those launches again. Look there for **Thrush splits**, which the fleet totals exclude. The Entity/Container/Trials maintains a working relationship with the Corporation.

## Comparing a whole batch

Open `saves/common/Black Box/` and find your batch by timestamp. Start with `summary.tsv`. If your spreadsheet asks for a delimiter, pick **Tab**.

| File | What to look for |
| --- | --- |
| `summary.tsv` | Win rate, ships lost, damage and EMP-only disables for each side across the batch. |
| `runs.tsv` | One row per side for each completed fight. Both show the outcome from your perspective, the objectives and the actual speed. **DCR file** gives you the path to the full report. |
| `settings.tsv` | Which fleets fought, battle size and the options you picked. |
| `1_fleets.tsv` | The ships, weapons, officers and skills that went into fight 1. |
| `1_ships.tsv` | How long each ship was on the field, what it did and whether it came home. |
| `weapons.tsv` | Damage and interceptions by side, ship class and weapon across the batch. |

A destroyer that spent half the fight in reserve had half the time to shoot. Check **Deployed seconds** before condemning the poor thing. The batch files count only hull damage under **Fighter hull**. For the full picture, check the shield and armor columns in the individual DCR export.

## Watch an ordinary battle

Press **Shift + F8** on the campaign map to hand future battles to the Admiral AI. Press it again to take command back for the next fight. The AI starts switched off. Each save remembers your choice. These are real campaign battles. Anything you lose stays lost.

Black Box always uses the Admiral AI. The refit simulator remains unaffected.

## License

Copyright © 2026 After/Aero. All rights reserved.

Black Box is free for personal, non-commercial use. You can publish your own fleet designs and test results, and share links to this repo, its [releases](https://github.com/After-Aero/Black-Box/releases) and the official downloads.

Making a submod or a compatibility patch? Go ahead. You can publish it and list Black Box as a required or optional dependency for your own non-commercial mod. Ship your own files and point players to the [official download](https://github.com/After-Aero/Black-Box/releases/latest).

Black Box is a mod for modders. It isn't publicly advertised and is only distributed through this repository. Making it a hard dependency for a publicly released mod might be ill-advised. Optional integration is probably the way to go.

If you’d like to share the files themselves, edit its files or use its code in another project, please get my written permission first. See the [full license](LICENSE).

#### **I would tell you to mind who you [share this](https://github.com/After-Aero/Black-Box) with, but you've demonstrated sufficiently good judgement by getting this far.**

*< The preceding statement/lie is part of the selection/elimination process. >*
