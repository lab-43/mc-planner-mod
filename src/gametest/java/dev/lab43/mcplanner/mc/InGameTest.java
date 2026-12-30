package dev.lab43.mcplanner.mc;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Stream;

import com.mojang.blaze3d.platform.InputConstants;

import dev.lab43.mcplanner.core.BuildList;
import dev.lab43.mcplanner.core.PlanObject;
import dev.lab43.mcplanner.mc.compat.Ui;
import dev.lab43.mcplanner.mc.gui.BuildScreen;
import dev.lab43.mcplanner.mc.gui.DisplayScreen;
import dev.lab43.mcplanner.mc.gui.LibraryScreen;
import dev.lab43.mcplanner.mc.gui.MarkerScreen;
import dev.lab43.mcplanner.mc.gui.ObjectScreen;
import dev.lab43.mcplanner.mc.gui.PlannerScreen;
import dev.lab43.mcplanner.mc.gui.WorldsScreen;

import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;

/**
 * The mod in the real game, the way a player uses it ({@code ./gradlew :26.4.1:runClientGameTest}): a plan file with a
 * path, a field, two buildings and a marker in a flat creative world; every screen; the item count; a chest that builds
 * the house; the wand's ghost, placing and undo; the commands. Fails when something isn't as it should be, and leaves
 * pictures in the run folder's {@code screenshots} for a person to look at.
 */
public final class InGameTest implements FabricClientGameTest {
    /** the flat test world's first free layer */
    private static final int Y = -60;
    private static final int W = 7, H = 5, L = 6;

    private ClientGameTestContext game;
    private TestSingleplayerContext world;

    @Override
    public void runTest(ClientGameTestContext context) {
        game = context;
        try {
            Path dir = game.computeOnClient(mc -> mc.gameDirectory.toPath());
            Path schematic = dir.resolve("schematics/test-house.schem");
            Files.createDirectories(schematic.getParent());
            house(schematic);
            Path plan = dir.resolve("test.mcplan");
            Files.writeString(plan, plan(schematic));
            try (TestSingleplayerContext w = game.worldBuilder().create()) {
                world = w;
                run(plan, schematic);
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void run(Path plan, Path schematic) {
        world.getServer().runCommand("gamemode creative @a");
        world.getServer().runCommand("time set noon");
        look(0, 0, 4, 20);
        game.waitTicks(20);
        game.runOnClient(mc -> planner().selectFile(plan));
        until("the plan is read", () -> planner().here().size() == 5);
        game.waitTicks(40);
        shot("01-overlay");
        // the number the HUD shows for the building looked at
        look(7, 6, 0, 10);
        until("the house's blocks are counted", () -> job() != null && job().counted());
        game.waitTicks(20);
        shot("02-hud-item-count");
        int total = progress()[1];
        check(total > 80 && progress()[0] == 0, "nothing of the house stands yet: " + progress()[0] + " of " + total);

        screens();
        commands();
        chest(total);
        wand(schematic, total);
    }

    // ---------------- screens ----------------

    private void screens() {
        game.getInput().pressKey(InputConstants.KEY_J);
        game.waitForScreen(PlannerScreen.class);
        game.waitTicks(3);
        shot("03-menu");
        // a click on the first row of the list opens that object (Minecraft's button numbers changed with 26.3)
        game.getInput().setCursorPos(200, 357);
        game.waitTick();
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        game.waitTicks(3);
        check(on(() -> Ui.screen(planner().mc) instanceof ObjectScreen), "a click on the list opens the object");
        screen("04-worlds", () -> new WorldsScreen(null));
        screen("05-display", () -> new DisplayScreen(null));
        screen("06-object", () -> new ObjectScreen(null, "house"));
        screen("07-build-it", () -> new BuildScreen(null, "house"));
        screen("08-library", () -> new LibraryScreen(null));
        screen("09-marker", () -> new MarkerScreen(null));
        game.setScreen(() -> null);
        game.waitTicks(2);
        // N: the overlay off and on
        game.getInput().pressKey(InputConstants.KEY_N);
        game.waitTicks(3);
        check(!on(() -> planner().config.overlay), "N switches the overlay off");
        game.getInput().pressKey(InputConstants.KEY_N);
        game.waitTicks(3);
        check(on(() -> planner().config.overlay), "N switches it on again");
    }

    private void screen(String name, Supplier<Screen> screen) {
        game.setScreen(screen);
        game.waitTicks(10);
        shot(name);
    }

    // ---------------- /mcplanner ----------------

    private void commands() {
        game.getInput().pressKey(o -> o.keyChat);
        game.waitTicks(3);
        game.getInput().typeChars("/mcplanner status ");
        game.waitTicks(10);
        shot("10-command-suggestions");
        // empty it first: Minecraft keeps an unsent line for the next time the chat opens
        for (int i = 0; i < "/mcplanner status ".length(); i++) game.getInput().pressKey(InputConstants.KEY_BACKSPACE);
        game.setScreen(() -> null);
        game.waitTicks(2);
        type("/mcplanner goto House");
        check("house".equals(on(() -> planner().navTarget() == null ? null : planner().navTarget().id)), "/mcplanner goto navigates to the house");
        shot("11-navigate");
        type("/mcplanner list");
        shot("12-list");
        type("/mcplanner stop");
        check(on(() -> planner().navTarget() == null), "/mcplanner stop ends it");
    }

    private void type(String command) {
        game.getInput().pressKey(o -> o.keyChat);
        game.waitTicks(3);
        game.getInput().typeChars(command);
        game.waitTicks(3);
        game.getInput().pressKey(InputConstants.KEY_RETURN);
        game.waitTicks(10);
    }

    // ---------------- a chest that builds ----------------

    private void chest(int total) {
        BlockPos at = new BlockPos(7, Y, 8);
        world.getServer().runCommand("setblock 7 " + Y + " 8 minecraft:chest");
        look(7, 5, 0, 20);
        game.waitTicks(10);
        check(at.equals(on(() -> planner().chests.lookedAt())), "the player looks at the chest");
        game.getInput().pressKey(o -> o.keyUse);
        until("the chest opens", () -> Ui.screen(planner().mc) != null);
        game.waitTicks(5);
        shot("13-chest");
        click("Build from chest");
        check(on(() -> planner().chests.chestAt(at) != null), "the chest is the house's chest now");
        int slot = 0;
        for (Map.Entry<String, Integer> e : on(InGameTest::costs).entrySet()) {
            for (int left = e.getValue(); left > 0; left -= 64) {
                world.getServer().runCommand("item replace block 7 " + Y + " 8 container." + slot++ + " with " + e.getKey() + " " + Math.min(64, left));
            }
        }
        game.waitTicks(5);
        shot("14-chest-filled");
        game.setScreen(() -> null);
        game.waitTicks(60);
        look(7, 2, 0, 5);
        game.waitTicks(20);
        shot("15-half-built");
        // everything is in the chest or stands: the count never asks for more, at any moment
        boolean built = false;
        for (int i = 0; i < 1200 && !built; i++) {
            game.waitTick();
            int missing = on(() -> planner().chests.lines(job(), planner().chests.atHand(planner().object("house"))).stream().mapToInt(BuildList.Line::missing).sum());
            if (missing != 0) check(false, "nothing is missing while the chest builds: " + missing);
            built = progress()[0] == total;
        }
        check(built, "the chest has built the house, and never asked for more");
        game.waitTicks(20);
        shot("16-built");
    }

    /** what the house still needs, by item */
    private static Map<String, Integer> costs() {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (BuildList.Line l : planner().chests.lines(planner().chests.job(planner().object("house")), Map.of())) {
            if (l.missing() > 0) out.put(l.item(), l.missing());
        }
        return out;
    }

    // ---------------- the wand ----------------

    private void wand(Path schematic, int total) {
        type("/mcplanner wand");
        for (int i = 0; i < 9 && !on(() -> planner().wand.held()); i++) {
            int slot = i;
            game.getInput().pressKey(o -> o.keyHotbarSlots[slot]);
            game.waitTicks(3);
        }
        check(on(() -> planner().wand.held()), "/mcplanner wand gives the wand");
        look(-20, -12, 180, 25);
        game.runOnClient(mc -> planner().wand.choose(schematic, "Test house", false, e -> {}));
        until("the wand has the house", () -> planner().wand.chosen() != null);
        game.waitTicks(20);
        shot("17-wand-ghost");
        int before = blocks(-40, -40, 0, -13);
        game.getInput().pressKey(o -> o.keyAttack);
        game.waitTicks(40);
        shot("18-wand-placed");
        check(blocks(-40, -40, 0, -13) - before == total, "the wand placed the whole house: " + (blocks(-40, -40, 0, -13) - before) + " of " + total);
        type("/mcplanner undo");
        game.waitTicks(20);
        check(blocks(-40, -40, 0, -13) == before, "undo took it back");
        game.getInput().pressKey(o -> o.keyUse);
        game.waitForScreen(LibraryScreen.class);
        game.setScreen(() -> null);
        game.waitTicks(2);
    }

    /** blocks over the ground in these columns */
    private int blocks(int x0, int z0, int x1, int z1) {
        return world.getServer().computeOnServer(s -> {
            int n = 0;
            for (BlockPos p : BlockPos.betweenClosed(x0, Y, z0, x1, Y + H + 2, z1)) if (!s.overworld().getBlockState(p).isAir()) n++;
            return n;
        });
    }

    // ---------------- helpers ----------------

    private static Planner planner() {
        return Planner.get();
    }

    private static BuildJob job() {
        PlanObject o = planner().object("house");
        return o == null ? null : planner().chests.job(o);
    }

    private static int[] progress0() {
        return BuildList.progress(planner().chests.lines(job(), Map.of()));
    }

    private int[] progress() {
        return on(InGameTest::progress0);
    }

    private <T> T on(Supplier<T> what) {
        return game.computeOnClient(mc -> what.get());
    }

    private void until(String what, Supplier<Boolean> is) {
        try {
            game.waitFor(mc -> is.get(), 1200);
        } catch (AssertionError e) {
            shot("failed");
            throw new AssertionError("MC Planner: never happened: " + what, e);
        }
    }

    private void check(boolean ok, String what) {
        if (!ok) {
            shot("failed");
            throw new AssertionError("MC Planner: not so: " + what);
        }
        Planner.LOG.info("MC Planner test: ok: {}", what);
    }

    private void look(int x, int z, int yaw, int pitch) {
        world.getServer().runCommand("tp @a " + x + ".5 " + Y + " " + z + ".5 " + yaw + " " + pitch);
        game.waitTicks(5);
    }

    /**
     * The game's own screenshot (F2) under our name. Not the test API's takeScreenshot: it draws one more frame outside
     * the game's frame loop, and there Minecraft leaves out every gizmo (our lines and label texts).
     */
    private void shot(String name) {
        Path dir = FabricLoader.getInstance().getGameDir().resolve("screenshots");
        try {
            Files.createDirectories(dir);
            Path to = dir.resolve("mcplanner-" + name + ".png");
            Files.deleteIfExists(to);
            List<Path> before = pictures(dir);
            game.getInput().pressKey(o -> o.keyScreenshot);
            for (int i = 0; i < 100; i++) {
                game.waitTick();
                List<Path> now = pictures(dir);
                now.removeAll(before);
                if (now.isEmpty()) continue;
                game.waitTicks(3); // still being written
                Files.move(now.get(0), to);
                return;
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        throw new AssertionError("MC Planner: no screenshot " + name);
    }

    private static List<Path> pictures(Path dir) throws IOException {
        try (Stream<Path> all = Files.list(dir)) {
            return new ArrayList<>(all.filter(p -> p.toString().endsWith(".png")).toList());
        }
    }

    /** a real click in the middle of the button with this label */
    private void click(String label) {
        double[] at = game.computeOnClient(mc -> {
            for (AbstractWidget w : Ui.widgets(Ui.screen(mc))) {
                if (!w.getMessage().getString().equals(label)) continue;
                double scale = (double) mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth();
                return new double[] {(w.getX() + w.getWidth() / 2.0) * scale, (w.getY() + w.getHeight() / 2.0) * scale};
            }
            return null;
        });
        check(at != null, "there is a button \"" + label + "\"");
        game.getInput().setCursorPos(at[0], at[1]);
        game.waitTick();
        game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        game.waitTicks(3);
    }

    // ---------------- the plan and the house (made here: no real builds in the repo) ----------------

    private static String plan(Path schematic) throws Exception {
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(schematic)));
        return """
                {"meta": {"name": "Test plan"}, "objects": [
                  {"id": "path", "kind": "path", "name": "Village path", "status": "planned", "y": %1$d, "width": 3, "material": "minecraft:gravel", "points": [[-14, 8], [2, 8], [2, 20]]},
                  {"id": "field", "kind": "area", "name": "Wheat field", "status": "in_progress", "y": %1$d, "material": "minecraft:wheat", "points": [[-14, 12], [-4, 12], [-4, 22], [-14, 22]]},
                  {"id": "house", "kind": "building", "name": "House", "status": "planned", "y": %1$d, "height": %2$d, "points": [[4, 12], [10, 12], [10, 17], [4, 17]],
                   "schematic": {"hash": "%3$s", "file": "test-house.schem", "size": [7, 5, 6], "turns": 0, "blocks": 149, "format": "sponge", "materials": []}},
                  {"id": "tower", "kind": "building", "name": "Tower", "status": "idea", "y": %1$d, "height": 9, "material": "minecraft:stone_bricks", "points": [[14, 12], [19, 12], [19, 17], [14, 17]]},
                  {"id": "well", "kind": "marker", "name": "Well", "status": "planned", "y": %1$d, "points": [[-1, 14]]}
                ]}""".formatted(Y, H, hash);
    }

    private static void house(Path to) throws Exception {
        List<String> palette = new ArrayList<>(List.of("minecraft:air"));
        byte[] data = new byte[W * H * L];
        for (int y = 0; y < H; y++) {
            for (int z = 0; z < L; z++) {
                for (int x = 0; x < W; x++) {
                    boolean edge = x == 0 || z == 0 || x == W - 1 || z == L - 1, corner = (x == 0 || x == W - 1) && (z == 0 || z == L - 1);
                    String b = "minecraft:air";
                    if (y == 0) b = "minecraft:cobblestone";
                    else if (y == H - 1) b = "minecraft:oak_slab[type=bottom,waterlogged=false]";
                    else if (corner) b = "minecraft:oak_log[axis=y]";
                    else if (edge && y == 2 && (x == 2 || x == W - 3)) b = "minecraft:glass";
                    else if (z == 0 && x == 3 && y < 3) b = "minecraft:air";
                    else if (edge) b = "minecraft:oak_planks";
                    else if (y == 1 && x == 1 && z == 1) b = "minecraft:crafting_table";
                    if (!palette.contains(b)) palette.add(b);
                    data[(y * L + z) * W + x] = (byte) palette.indexOf(b);
                }
            }
        }
        CompoundTag names = new CompoundTag(), blocks = new CompoundTag(), s = new CompoundTag(), root = new CompoundTag();
        for (int i = 0; i < palette.size(); i++) names.putInt(palette.get(i), i);
        blocks.put("Palette", names);
        blocks.putByteArray("Data", data);
        s.putInt("Version", 3);
        s.putInt("DataVersion", 4671);
        s.putShort("Width", (short) W);
        s.putShort("Height", (short) H);
        s.putShort("Length", (short) L);
        s.put("Blocks", blocks);
        root.put("Schematic", s);
        NbtIo.writeCompressed(root, to);
    }
}
