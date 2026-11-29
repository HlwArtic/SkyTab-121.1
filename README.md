# SkyTab — cleaner, customisable tab list for FakePixel Skyblock (Fabric 1.21.1)

SkyTab replaces the 80-cell, 4-column Skyblock tab with a compact layout built from the same data.
Previews built from real tab dumps are in `docs/previews/`.

## Safe with other mods (Aetheria, NEF, ...)
SkyTab **only changes how the tab list is drawn**. It never edits the player list, display names, header or footer,
and it does not touch packets. Mods that read the tab data keep receiving exactly what the server sent.
If SkyTab is switched off, you are on another server, the tab is not a Skyblock tab, or anything throws an error,
the normal vanilla tab list is drawn instead (3 errors in a row disable SkyTab until `/skytab reload`).
The only thing that could conflict is another mod that also *draws* the tab list by hooking `PlayerListHud.render`.

## Build
Needs JDK 21+ (the Fabric template's CI uses JDK 25).
* **GitHub (easiest):** create a repo, upload this folder, open *Actions → build*, download the `skytab-jar` artifact.
  Use the jar WITHOUT `-sources` in its name.
* **Local:** `./gradlew build` → `build/libs/skytab-1.0.0.jar`.
Put the jar in `mods/` (needs Fabric API, Minecraft 1.21.1).
If Gradle cannot resolve `yarn_mappings`, check https://fabricmc.net/develop for the 1.21.1 value and edit `gradle.properties`.

## Editing the tab (live editor)
`/skytab` -> **Edit tab** (or `/skytab edit`) shows the real tab of the area you are in. Click a line to select it, **drag** it to
move it (also into another column), and use the buttons: **+ Add** (sorted into categories: Spacing & text, Stats, Skills & pet, Mining, Garden, Dungeon ...), **Edit text**, **Delete**, **+ Column**, **Reset** (click twice).
Every displayed line is selected, moved and deleted on its own, even when the layout produced it as part of a block (the editor splits such entries into single lines the first time you act on one; the tab looks exactly the same). The player list is split into its heading (`{players:title}`) and the list itself (`{players:list}`); the list moves as one unit. Deleted lines stay deleted (they are remembered in the layout's `drop` list). Every area type (Private Island, Hub, Crimson Isle, Dungeons,
The Garden, Dwarven Mines, Crystal Hollows) keeps its own layout: the first time you edit one it starts as a copy of the default layout.
Other areas (Birch Park, The End ...) share the default layout. In `skytab.json` these are `layouts` entries with
`"mode": "dungeon"` (modes: island, hub, crimson_isle, dungeon, garden, dwarven_mines, crystal_hollows) or `"areas": ["Birch Park"]`
for one exact area name (exact names win over area types).

## Settings menu (`/skytab`)
Edit tab · Custom tab ON/OFF · Players · Appearance. Hover any button for a tooltip.
`hide`, presets, reload etc. are still available in `skytab.json` and via `/skytab preset ...` / `/skytab reload`.

## Use
* `/skytab` – settings screen (buttons only, works on touch). Also bindable: Controls → SkyTab.
* `/skytab toggle`, `/skytab reload`, `/skytab preset default|compact|minimal`
* `/skytab dump` – writes `config/skytab-dump.txt` (raw tab text + parsed structure). Send it if an area looks wrong.
* Config file: `config/skytab.json` (edit, then `/skytab reload`).

## How the config works
Tab text is parsed into **groups** (Players, Server Info, Account Info, Party, ...) → **blocks** (Skills, Pet, Stats, Forges ...)
→ **lines** (`Label: value`). Your layout is a list of **panels** (columns); each panel is a list of template lines.

| Template | Meaning |
|---|---|
| `&a &l &#RRGGBB` | colours/styles, `&&` = literal & |
| `{strength}` | value of the `Strength:` line (server colours kept) |
| `{strength.plain}` `{strength.num}` | value in your colour / just the number |
| `{key\|fallback}` | fallback text when the line does not exist |
| `{dungeon>secrets_found}` | line `secrets_found` inside block `dungeon` (for duplicate labels) |
| `{? &7Gems {gems}?}` | optional part, removed if a placeholder inside has no value |
| `{inline:skills}` | the block's lines on one line |
| `{block:stats}` `{body:pet}` `{group:party}` `{players}` | multi-line placeholders |
| `{rest}` `{rest:server_info}` | everything not already placed (so new/unknown lines are never lost) |
| `<center>` `<right>` prefix, `---`, empty line, `{blank}` | alignment, rule, small gap, a full empty line |

A line whose placeholder has no value is dropped completely. Names are case-insensitive, spaces become `_` (`Crit Chance` → `crit_chance`).
`layout.drop` = keys that `{rest}` skips; top-level `hide` = keys never shown anywhere (the settings screen edits this).
A layout with `"areas": ["Dungeon"]` is only used in that area; the first layout without `areas` is the fallback.
Players: `players.sort` = server/level/name, `stripIcons`, `highlightSelf`, `max`. Style: colours, opacity, scale, spacing, `autoFit`.

## Tests
`sh selftest/run.sh -v` compiles the pure-Java core (no Minecraft needed) and checks it against the real FakePixel dumps in `selftest/fixtures`
(every line must be shown or deliberately dropped), plus template/parser unit tests.
