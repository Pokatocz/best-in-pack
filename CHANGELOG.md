# Changelog

## 0.11.1 – REI on Minecraft 26.4
- REI works on Minecraft 26.4 and 26.4.1 (Fabric and NeoForge): click a row to see how to craft the item, right-click to
  see what it is used for, press B over an item in REI's list to open its row. Items hidden in REI are left out of the
  rankings.
- Only the Fabric and NeoForge files for 26.4 – 26.4.1 are new. Nothing changed for the other versions, their files stay
  at 0.11.0.

## 0.11.0 – a tidier screen, choose the enchantments, edit the config live
- Fewer buttons: the types (helmets, boots, pickaxes…) are pictures beside the search box, and **Have**, **Details**,
  **Enchanted** and the help moved into one small menu, **Options**. Tabs, search box and table are in line now, and
  one more row fits.
- New in that menu: the line under **Best enchantments** opens a list of the enchantments that change a number in the
  tab. Tick the ones you want and set the level of each, also above the highest level of your pack (Shift-click:
  10 levels at once).
- Weapons can also have Smite, Bane of Arthropods and others that do not always work. The numbers are then for when
  they work, such as a hit on undead. (Armor only has those that always work: Fire Protection adds the same to every
  piece and does not tell which one is better.)
- The highest levels are the ones your modpack allows: with a mod that raises them (Apotheosis), Sharpness
  now counts with level IX, not V.
- **Blocks %** follows mods that change how much armor and Protection take off a hit (Apothic Attributes).
- What you set is kept in `bestinpack.json` (`"enchantments"`), so modpack authors can ship it with their pack.
- Edits of `bestinpack.json` and `overrides.json` count as soon as you save the file, also while the screen is open and
  in big packs. The screen says what is wrong with a file; one that cannot be read (a missing comma) is left alone and
  changes nothing until it is right.
- Fixed: a settings file that cannot be read is never written over. Before, a `}` too early made the game leave out
  everything behind it without a word, and a `bestinpack.json` that could not be read at the start of the game was
  replaced by the defaults.
- Fixed: the Config button in the mod list (Forge and NeoForge) no longer writes over a `bestinpack.json` that was
  edited while the game was running.
- Fixed: where enchantments from mods do not go together, the best combination of them is found.

## 0.10.0 – smooth in big packs, and enchantments
- No more long freeze a moment after joining a world or when Best in Pack opens, and much smoother tabs and scrolling
  in packs with hundreds of mods:
  - The rankings are made a few milliseconds at a time after you join a world, not all at once. When something changes
    (you hide items in JEI, REI or EMI, or edit the config), the last rankings stay until the new ones are ready.
  - A tab is sorted and its texts are prepared before you open it.
  - New icons come in over a few frames. Packs with ModernFix's dynamic resources load an item's model only when its
    icon is first drawn – Best in Pack now loads the next ones ahead (Minecraft 1.18 – 1.21.1).
- New switch **Enchanted** in Armor and in Weapons & Tools: the stats with the best enchantments on every piece.
  Damage and DPS with Sharpness, mining speed with Efficiency, and for armor how much of a hit one piece blocks with
  Protection. Enchantments from other mods count too when they always work; Smite or Fire Protection do not. Point at
  a number to see which enchantments it is with and what it is without them.
- The creative inventory and its search are not touched any more while the rankings are made.

## 0.9.9 – fixes
- Minecraft 26.4.1: one file per loader for 26.4 and 26.4.1 (Forge 67 and 68).
- Hidden items (config, JEI, REI, EMI) no longer get a rank or a row of their own when you hold them.
- `onlyDiscovered`: the tooltip and the open key no longer give away the place of an item you never had.
- The gear button no longer writes over a `bestinpack.json` that was edited while the screen was open.
- One bad entry in `hiddenItems`, `hiddenMods` or a `"top"` list costs only that entry; a wrong `openKey` keeps B.
- `overrides.json`: a mining speed of 0 gives a tool score of 0; speeds, times and durability cannot go below 0.
- A tool whose rules allow only some blocks gets the tier of what it really mines. An item a pack made a tool by
  its tool component alone is ranked in the hand (1.20.5 and newer).
- Rows shown as one line always share one rank; pieces with equal numbers in another slot, type or tier are told
  apart.
- Hiding or showing items in JEI or REI while playing updates the rankings (it did not with REI, and with JEI on
  1.18 – 1.19.4).
- **Have** follows what you pick up while the screen is open.
- Worlds whose names differ only in capitals or spaces no longer share discoveries and the welcome message.
- Servers on 26.3 and newer: no fuel rank in tooltips either – burn times cannot be read there.
- Less memory is kept after closing inventories and after leaving a single-player world.
- JEI is out for 26.4 on Fabric and NeoForge and opens recipes there; JEI for 26.4.1, REI and EMI are not out yet.

## 0.9.8 – for modpack authors
- New file `config/bestinpack/overrides.json`: a modpack can set the numbers of single items (`"dps": 60`, `"+4"`,
  `"x1.5"`, `"+20%"`) and put items on top of a ranking in its own order (`"top"`). For gear whose strength is not
  in its numbers – special abilities, combos, late-game weapons.
- `"showMarks"` decides whether players see what the pack set (another colour, "Set by the modpack" in tooltips).
- Without the file nothing changes.
- Tested on every loader and game version (85 combinations).
- Added on 2026-12-09: Fabric and NeoForge for Minecraft 26.4; Forge for 26.4 followed on 2026-12-10. JEI and REI have
  no 26.4 release yet, so clicking a row opens no recipe there until they do. The other 48 files are unchanged.

## 0.9.7 – your own gear
- Armor, weapons and tools are ranked by the stats of the piece itself. Gear with stats of its own (Silent Gear,
  bonuses from item rarity mods) shows its own rank in the Shift tooltip and its own row under **Have**, and B
  jumps to it. Wear, names and enchantments do not change the rank.
- Silent Gear's sample pieces in the creative inventory are ranked one by one (Forge 1.18.2 and 1.19.2,
  NeoForge 1.21.1 – 26.3).
- Fixed: some mod fuels could be missing right after joining a world.
- Tested on every loader and game version (85 combinations).

## 0.9.6 – creative search fix
- Fixed: with Best in Pack installed, the search in the creative inventory found nothing (Minecraft 1.21 and newer,
  all loaders; [#3](https://github.com/Pokatocz/best-in-pack/issues/3)). Best in Pack builds the creative tabs to
  read their items. From 1.21 the creative screen fills the game's search only when it builds the tabs itself, so
  it found them already built and left the search empty. Best in Pack now makes the game forget that build, and
  the screen builds the tabs and the search as it does without the mod.
- Fixed: the letter B typed into the creative inventory search or the recipe book search opened Best in Pack
  instead of being written (all versions).
- All 48 files are rebuilt; nothing else changed.
- Tested: the in-game test now also searches the creative inventory and types B into both search boxes. It ran in
  a real install of every loader and game version (85 installs, 55 of them with JEI – everywhere a JEI release
  loads), again with EMI and REI in 9 more runs, and every release JAR was started on every game version it covers.
- Tools: `tools/prodcheck.sh` stops at once when the loader refuses the mods (for example a recipe viewer made for
  a newer game version) instead of waiting for the timeout.

## 0.9.5 – Minecraft 1.18 – 1.19.4
- Fabric and Forge for every Minecraft version from 1.18 to 1.19.4 (10 more files, same features; NeoForge did not
  exist yet). The 38 files for 1.20 – 26.3 are unchanged.
- Recipe viewers on these versions: JEI 9 – 13 (its API changed with almost every game version, so Best in Pack
  finds JEI's functions by name there), REI 7 – 11, and EMI where EMI exists (Fabric from 1.18.2, Forge from 1.19.2).
  REI for Forge 1.18 – 1.18.1 also answers to the name "jei"; REI's own bridge is used then.
- What old viewers cannot do stays out: JEI 9.0 – 9.3 cannot tell what is hidden, JEI before 11.5 does not report
  hiding while you play (it counts from the next join), EMI before 1.0 cannot hide items, and EMI 0.4 (1.19, 1.19.1)
  opens its recipe screen over the inventory.
- The Forge files name the oldest Forge they need where it matters: 40.0.47 on 1.18.2 and 41.0.94 on 1.19.
- Tools: `tools/forgemin.py` (the oldest Forge build a JAR resolves against); an install cache, an older Fabric
  loader / Fabric API and an older Forge build on request in `tools/prodcheck.sh`; a chosen JEI release in
  `tools/testmods.py`.

## 0.9.5 – EMI
- EMI support, the same as JEI and REI: click a row for the recipe (right-click for uses), press B over an item in
  EMI's item list to jump to its row, items hidden in EMI are left out of the rankings, and EMI's own
  "view recipes" / "view uses" keys work on the rows.
- EMI exists for Fabric 1.20–1.21.1, Forge 1.20–1.20.2 and NeoForge 1.20.4–1.21.1, so the bridge is in those ten
  files. With EMI and JEI both installed, EMI is used (EMI takes over JEI's screens). The other 28 files only
  carry the new version number.
- Known (not new, found by the new real-install test): JEI for Forge 1.20.2 only starts when the first inventory
  screen opens. Until then a click on a row answers "The recipe viewer is still loading". EMI is not affected.
- Tools: `tools/smokeemi.sh` (the in-game test with EMI), `tools/prodself.sh` (the whole in-game test in a real
  install with a chosen recipe viewer) and `tools/verifyall.sh` (`verify.py` for every build).

## 0.9.4
- The release JARs no longer include the in-game self-test (`SmokeTest`, which drives the mouse with `xdotool`
  on the test machine). It only runs in development runs; `gradle build -PwithSelfTest` keeps it. No gameplay changes.
- `tools/jarcheck.py` checks every release JAR before publishing; `tools/prodcheck.sh` / `tools/prodall.sh` start
  the JARs in real Fabric, Forge and NeoForge installs of every game version they cover.
- Self-test: works in remapped production installs too and steps over the loader's "loaded with warnings" screen.

## 0.9.3 – Minecraft 1.20.x
- Fabric, Forge and NeoForge for every Minecraft version from 1.20 to 1.20.6 (11 more files, same features).
  NeoForge 1.20.1 uses the Forge 1.20–1.20.1 file.

## 0.9.3
- Modpacks can set the default open key in `config/bestinpack/bestinpack.json` (`"openKey": "N"`).

## 0.9.2
- No false "key conflict" chat warning on 1.21.11+ (vanilla's F3 + B debug key is not a clash).

## 0.9.1
- Only items that are in the creative inventory are ranked (the same list JEI shows), so debug items without a
  recipe stay out. `onlyCreativeItems: false` brings back every registered item.

## 0.9.0
- Fabric, Forge and NeoForge for every Minecraft version from 1.21 to 26.3 (27 files).
- First-join chat hint ("Press B to see…") and a warning when another mod uses the same key – both can be
  switched off in the config.
