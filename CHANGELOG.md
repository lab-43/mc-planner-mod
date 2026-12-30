# Changelog — MC Planner mod

What players read on Modrinth and on the GitHub release page. One line per change, in plain words.
New changes go under "Unreleased"; `pnpm release:mod <version>` turns it into the version's section (docs/RELEASES.md).

## Unreleased

## 1.0.0 — 2026-12-30

- **More Minecraft versions:** besides 26.2, MC Planner now runs on 26.4, 26.3 and 1.21.11, with everything it can do. Each has its own file: take the one for your Minecraft.
- **What a building still needs:** J → a schematic building → Build it… lists every block: how many are placed, how many you carry and how many to get. Click a block and the places it goes are marked in the world.
- **In the HUD, live:** look at a schematic building (or stand in it) and the HUD shows how much of it stands and the blocks it still needs, the most missing first, counting what you carry and what is in its chest. Switch it off with Display… → What a building needs.
- **Build from the chest itself:** open a chest or a barrel in or next to a planned building: beside its slots you see what the building still needs, with Build from this chest, Track with this chest and Stop. Holding a chest inside a building, the mod reminds you once.
- **Tracking chest:** look at a chest or a barrel and press Track with this chest. It shows over itself what the building still needs, counting what's in it. Works on any server.
- **Building chest:** in worlds you host, Build from this chest places the blocks you put into it, from the bottom up, and shows over itself how many of each it still needs.
- **Builds from mc-planner.com come by themselves:** a free build in your plan shows its blocks without you downloading the file, also after the build was fixed.
- **The wand, for creative mode:** `/mcplanner wand` gives you one. Right-click opens the library: your own schematic files and the free builds of mc-planner.com. The build shows as a ghost where you point, left-click places it, sneak and right-click turns it, `/mcplanner undo` takes it back. Placing works in worlds you host.
- **Labels keep clear of each other:** where two would overlap, the farther one moves up.
- After starting the game again, a shared world says "live" as soon as the server has answered, not "saved copy". Grey text in the menus is easier to read.
- Distances in the menu, the HUD, the labels and `/mcplanner list` are all measured to the object's edge, so "nearest first" is right everywhere. The height range of a building no longer counts one block too many.

## 0.3.0 — 2026-11-11

- **Free for everybody:** the mod no longer checks for an MC Planner plan. Plan files open without an account, and shared worlds show for everyone in them. Paused worlds show read-only instead of nothing. (Mojang's rules for mods don't allow a mod to check for a paid plan.)
- Offline, the last saved copy of a shared world shows however old it is.
- **Crash report:** when Minecraft crashed with the mod in the crash, or the mod hit an error, the menu (J) offers Crash report. It shows the whole report first, without your name, worlds or servers, and sends it to Lab43 only if you press Send.

## 0.2.0 — 2026-10-02

- First public release: see your MC Planner plans inside Minecraft — paths, areas, buildings and markers on the terrain, each with a label.
- Objects with a block set in the planner show that block's texture: gravel roads, ponds of water, wheat fields, stone brick walls.
- Schematic buildings show as see-through ghost blocks when the schematic file is on your computer. Blocks you've already built disappear.
- Navigate to any object, see what's next in the HUD, set statuses and drop markers in-game — your friends see it in the app at once.
- Works with Sodium and Iris shader packs, on any server (client-side only).
- Needs an active MC Planner plan (Cloud, Team, Lifetime or the 7-day trial) — yours, or the one of the friend whose shared world you're in. Without one, the menu shows what's missing and offers the free trial; plan files stay open offline for 72 hours after the last check.
- The menu has a Help button that opens the guide on mc-planner.com.
