# MC Planner for Minecraft (Fabric mod)

See your [MC Planner](https://www.mc-planner.com) plans **inside Minecraft**: paths, areas, buildings and markers
from app.mc-planner.com, or from a `.mcplan` file, drawn as an overlay in the world. Sign in with your Lab43 account,
walk to what's next, and mark it done. The mod runs on the client only and works on any server (the server needs
nothing).

**The mod is free and works for everybody.** Plan files open without an account; shared worlds need a free Lab43
account and an invite to the world. The mod never checks whether you have an MC Planner plan. More:
[mc-planner.com/mod](https://www.mc-planner.com/mod) · [how the mod works](https://www.mc-planner.com/academy/mod).

| | |
|---|---|
| Minecraft | **26.4** (and 26.4.1), **26.3**, **26.2**, **1.21.11**: a jar for each |
| Loader | Fabric Loader and **Fabric API** (required); the oldest that work are in `versions/<minecraft>/gradle.properties` |
| Optional | Mod Menu (adds a "Configure" button that opens the MC Planner menu) |
| Java | 25 for Minecraft 26.x, 21 for 1.21.11 (what Minecraft itself needs) |
| Licence | [AGPL-3.0-only](LICENSE) |

Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.

### About this repository

This is the source of the mod as released: every release copies the folder `apps/fabric-mod` of the MC Planner
monorepo here as one commit, tags it (`v0.2.0`, …) and builds the release from this repository's code
(`.github/workflows/release.yml` → the jar on the Releases page and on Modrinth). Bug reports and ideas are welcome in
[Issues](https://github.com/lab-43/mc-planner-mod/issues). Pull requests are read too, but changes are made in the
monorepo and arrive here with the next release, so a merged PR shows up as part of a release commit.

## Install

Put the jar for your Minecraft version (`mcplanner-<version>+mc<minecraft>.jar`) into your instance's `mods` folder, next to Fabric API. In the Modrinth app:
Profile → ⋯ → Open folder → `mods`.

## Use

| | |
|---|---|
| **J** | MC Planner menu: account, which plan, overlay switches, filters, and the objects near you (click one for details) |
| **N** | Show / hide the plan |
| *(unbound)* | "Add a marker here", "Navigate to the nearest unfinished object". Set them in Options → Controls → MC Planner |
| `/mcplanner` | Opens the menu. Subcommands: `reload` · `toggle` · `list` (clickable) · `goto <name>` · `stop` · `marker [name]` · `status <idea\|planned\|in_progress\|done>` (sets the status of the object you're standing in) · `wand` · `undo` |

1. **Sign in** (menu → Sign in). Minecraft shows a code and opens `auth.lab43.dev/device`. Sign in there with your
   Lab43 account (the same one as for MC Planner), check the code and press **Connect**. The mod never sees your
   password. It gets its own token, which you can disconnect at any time on auth.lab43.dev/account.
2. **Choose a plan**: one of your shared worlds, or a `.mcplan` file. The mod finds files in `Documents\MC Planner`
   (where the desktop app saves with Ctrl+S) and in `<instance>/mcplanner/plans`. You can also drop a file onto the
   window. The choice is remembered per save and per server. A shared world with the same name as your save is
   picked automatically.
3. **In the world**:

   | Kind | Shown as |
   |---|---|
   | Paths | Tiles on every block to pave, with an outline and a centre line, following the terrain |
   | Areas | An outline along the block edges that follows the terrain, with posts at the corners, and a fill |
   | Buildings | See-through boxes with storey lines and a roof |
   | Markers | A block outline with a beam |

   An object with a block set in the app (a gravel path, a pond of water, a wheat field, stone brick walls) shows that
   block's texture on its tiles, fill, walls and roof, from your own game's textures (resource packs and modded blocks
   included). Without a block it's drawn in its colour. **Display → Block textures** switches this off.

   **Schematic buildings** show their blocks as see-through ghost blocks, like in the app, when the schematic file is
   on this computer. The shared plan never carries the file (builds belong to their creators), so the mod looks for it
   by its fingerprint in the instance's `schematics` folder, Downloads, Desktop and `Documents\MC Planner` — it only
   reads them, nothing is uploaded. Blocks you've already built disappear, so what's left is what's still to build.
   A free build of mc-planner.com comes
   from there by itself (only the very file the plan means). Without the file you see the box; the object's screen (J → the building) says where to put it.

   **Build it** (J → a schematic building → Build it…): every block it needs, with how many are placed, how many you
   carry and how many to get; click a line and the places it goes are marked in the world. A chest or a barrel you look
   at can **track** the building (it shows over itself what's still needed; on any server) or **build** it (it places the
   blocks you put into it, from the bottom up; only in worlds you host, because the mod is client-side). Named or
   enchanted items in the chest are left alone, and nothing that stands in the way is broken.

   **The wand** (creative mode, `/mcplanner wand`): a named blaze rod. Right-click opens the library (your own schematic
   files, and the free builds of mc-planner.com), the build shows as a ghost where you point, left-click places it, sneak
   and right-click turns it, `/mcplanner undo` takes the last one back. Placing works in worlds you host; on a server the
   wand only shows the ghost. Undo brings back the blocks with what was inside them (builds of up to 1.5 million blocks).

   Every object gets a label: name, kind, status and distance. **Ideas** are paler, **in progress** pulses, and
   **done** is hidden unless you switch it on.
4. **HUD** (top left by default): the plan's name and whether it's live, the navigation target with an arrow and
   distance, and the object you're standing in.
5. **Changes** in shared worlds where you're an editor (not a viewer, and not a paused world):
   - set the status of objects (menu → object → Idea / Planned / In progress / Done, or `/mcplanner status done`);
   - add markers where you stand.

   Friends in the app see the change at once. The mod fetches the plan every 10 s (only what changed, using an
   ETag). Plan files reload by themselves when the app saves them again.

**No plan check.** The mod never asks about anyone's MC Planner plan: Mojang's usage guidelines don't let a mod check
whether a player has an out-of-game product or service that changes what it does in the game. Plan files open for
everybody, without an account. Shared worlds show for their members. A paused world (in MC Planner, its owner's plan
doesn't keep it live) shows read-only, as it does in the app; it's editable again when it's live. Offline, the last
saved copy of a shared world shows however old it is. **Help** at the top of the menu opens the guide on
mc-planner.com.

**Crash report.** When Minecraft crashed with the mod in the crash (found in `crash-reports/` when the game starts), or
the mod caught an error in its own code, the menu shows **Crash report** at the top left. It shows the whole report:
Minecraft's crash report, the errors, versions, the GPU, the mod's settings and the log's lines about the mod, with the
player's name and id, tokens, the home folder, IP addresses, emails and world and server names taken out. **Send to
Lab43** posts it once to auth.lab43.dev (no sign-in key); nothing is sent without that click. Send or Don't send, the
same crash isn't offered again (`crashReportSeen` in `config/mcplanner.json`).

Settings are in `config/mcplanner.json` (Display… in the menu). The sign-in token is stored **outside** the instance,
in `~/.lab43/mcplanner-minecraft.json`, so exporting or sharing a modpack never includes it. (0.2.0 kept a plan check
next to it, `mcplanner-access.json`; the mod deletes that file when it starts.) The last copy of each plan
is kept in `<instance>/mcplanner/cache/`, so the overlay also works offline.

## Build

```bash
./gradlew build                       # needs JDK 25; every version's jar in build/libs, runs coreTest + meshTest for each
./gradlew :26.4.1:build               # one Minecraft version
./gradlew :26.4.1:runClient           # that Minecraft with the mod, for development
./gradlew :26.4.1:runClientGameTest   # plays through the mod in the real game by itself (src/gametest), with pictures in
                                      # versions/26.4.1/build/run/clientGameTest/screenshots
```

**Minecraft versions.** One source tree builds them all: `src/main` is shared, and what Minecraft changed between
versions sits behind the small classes of `mc/compat`, one set per range in `src/compat/<range>`. A version is a folder
`versions/<minecraft>` with a `gradle.properties` (its Fabric API, the versions its jar allows, which compat folders it
uses). A new Minecraft version: copy the newest folder, change the numbers, build, and give what no longer compiles its
own compat folder. Then run its `runClientGameTest` and look at the pictures. `mc/` has no `if` on the Minecraft version,
and no key or mouse button as a number (they changed with 26.3): use `InputConstants`.

Releases are made from the MC Planner monorepo (`pnpm release:mod`), built by `.github/workflows/release.yml` in this
repository and published to Modrinth by `publish.yml`. `tools/make-icon.py` draws the icon (128 px for the jar,
`modrinth/icon.png` at 512 px).

Without access to Fabric's maven (e.g. in a sandbox), `tools/build-jar.sh` compiles against the jars of an existing
Minecraft 26.x install (`MC_VERSION`, default 26.2). Minecraft 26.x isn't obfuscated and the mod has no mixins, so this jar is identical in function.
`tools/test-core.sh` (core, Java 17 compatible) and `tools/test-mc.sh` (overlay geometry) run the tests without
Gradle.

## Code

| Path | What |
|---|---|
| `core/` | Version-independent, plain Java 17 + Gson. The plan model and parser (a port of the web app's TypeScript plan model; the parity fixtures in `src/test/resources/fixtures` come from it — `tools/gen-fixtures.ts` only runs inside the monorepo), the hub device sign-in (`HubClient`, `DeviceLogin`), the mod API client (`PlannerClient`), polling (`PlanSync`; a paused world comes read-only, servers before 2026-11-11 answered 402), config, token storage, local files, cache. The same for every Minecraft version |
| `mc/` | The Minecraft side, shared by all versions. `McPlannerClient` (entrypoint, keys, events), `Planner` (state: account, source, plan, navigation, edits), `Hud`, `Commands`, `render/` (`Shape` → `Mesh` → gizmos + fills; `Materials` = block textures), `gui/` (screens), `compat/` (what differs between Minecraft versions: `Gfx`, `Ui`, `Hooks`, `Sys`, `Blocks`, `Models`, `Cmd`, `DrawScreen`; `ModMenuEntry`) |

Drawing goes through Minecraft's own render API, no raw OpenGL, so the mod also works with Minecraft's Vulkan
backend:
- **Lines and label text:** gizmos (`net.minecraft.gizmos`, vanilla's debug drawing).
- **Fills** (tiles, area fill, walls, roofs): custom geometry with the banner-pattern render type (1.21.11: the entity
  type without outline) (translucent, entity
  vertex layout, no depth write), textured from the block atlas or a white texture. Not gizmo quads: shader packs
  (Iris) have no program for vanilla's `debug_filled_box` and drop them. Walls and roofs are written from both sides
  (that render type culls back faces), and fills never go below alpha 31/255 (Iris discards alpha ≤ 0.1).
- **Label backdrops:** the text render types with a white texture (26.3 has no text-background types any more).

Work is split into two steps:
- **End of level extraction:** terrain heights are read and the meshes are built, under a per-frame budget.
- **`BEFORE_GIZMOS`:** the gizmos and the custom geometry are handed over in the same frame.

Meshes are culled per 16×16 cell by distance and frustum; long lines and big quads are split at the cell borders.
