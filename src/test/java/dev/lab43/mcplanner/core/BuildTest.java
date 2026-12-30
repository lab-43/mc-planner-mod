package dev.lab43.mcplanner.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** What a building needs, its chests, and the list of free builds. */
final class BuildTest {
    private BuildTest() {}

    static void run() throws Exception {
        list();
        chests();
        library();
        labels();
        distance();
    }

    private static void labels() {
        LabelSpace s = new LabelSpace();
        is("a first label stays", s.place(0, 0, 2, 1, -1, false), 0.0);
        is("one beside it stays", s.place(5, 0, 2, 1, -1, false), 0.0);
        is("one over it moves up, just clear of it", s.place(1, 0.5, 2, 1, -1, false), 1.5);
        is("the next one goes over both", s.place(0, 0, 2, 1, -1, false), 4.0);
        is("no room within three heights: left out", Double.isNaN(s.place(0, -1, 2, 1, -1, false)), true);
        is("…but never the one navigated to", s.place(0, -1, 2, 1, -1, true), 0.0);
    }

    private static void distance() {
        PlanObject.Builder b = PlanObject.builder("house", Kind.BUILDING);
        b.points = new int[][] {{0, 0}, {6, 5}};
        PlanObject o = b.build();
        is("in it", o.distanceTo(3, 3), 0.0);
        is("from its far edge, the last block included", o.distanceTo(10, 3), 3.0);
        is("round the corner", o.distanceTo(-3, -4), 5.0);
    }

    private static void is(String what, Object actual, Object expected) {
        TestMain.eq(expected, actual, what);
    }

    private static void list() {
        Map<String, int[]> totals = Map.of("minecraft:oak_planks", new int[] {100, 40}, "minecraft:glass", new int[] {8, 8}, "minecraft:torch", new int[] {4, 0});
        List<BuildList.Line> l = BuildList.lines(totals, Map.of("minecraft:oak_planks", 10, "minecraft:torch", 64), id -> id.substring(10));
        is("the most missing comes first", l.get(0).item(), "minecraft:oak_planks");
        is("left", l.get(0).left(), 60);
        is("missing", l.get(0).missing(), 50);
        is("what's done comes last", l.get(2).item(), "minecraft:glass");
        is("at hand: nothing missing", l.get(1).missing(), 0);
        int[] p = BuildList.progress(l);
        is("progress", p[0] + "/" + p[1], "48/112");
        is("never 100 % before the last block", BuildList.percent(999, 1000), 99);
        is("stacks", BuildList.stacks(197), "3 stacks + 5");
        is("one stack", BuildList.stacks(64), "1 stack");
        is("carried and in the chest", BuildList.plus(Map.of("a", 1, "b", 2), Map.of("b", 3)), Map.of("a", 1, "b", 5));
        is("all carried", BuildList.where(48, 48, 10), "on you");
        is("no chest", BuildList.where(48, 5, 0), "on you");
        is("all in the chest", BuildList.where(48, 0, 48), "in the chest");
        is("some of each", BuildList.where(48, 20, 28), "on you and in the chest");
        List<String> label = BuildList.label("Cottage", l, true, 3);
        is("label: name and progress", label.get(0), "Cottage · 42 %");
        is("label: what's missing", label.get(2), "oak_planks: 50 more (10 here)");
        is("label: only what has to be fetched", label.size(), 3);
        is("label: done", BuildList.label("X", BuildList.lines(Map.of("minecraft:stone", new int[] {3, 3}), Map.of(), x -> x), false, 3).get(1), "Done");
    }

    private static void chests() throws Exception {
        Path dir = Files.createTempDirectory("mcp-chests");
        Path f = dir.resolve("mcplanner-chests.json");
        ChestBook b = new ChestBook(f);
        is("no chests at first", b.in("sp:World").size(), 0);
        b.bind("sp:World", "minecraft:overworld", 1, 2, 3, "house", ChestBook.AUTO).stock.put("minecraft:stone", 5);
        b.save();
        ChestBook again = new ChestBook(f);
        ChestBook.Chest c = again.of("sp:World", "house");
        is("kept", c != null && c.auto() && c.x == 1 && c.stock.get("minecraft:stone") == 5, true);
        is("another world has none", again.in("mp:server").size(), 0);
        again.bind("sp:World", "minecraft:overworld", 1, 2, 3, "barn", ChestBook.TRACK);
        is("a chest has one building", again.in("sp:World").size(), 1);
        again.bind("sp:World", "minecraft:overworld", 9, 2, 3, "barn", "nonsense");
        is("a building has one chest", again.in("sp:World").get(0).x, 9);
        is("an unknown mode tracks", again.in("sp:World").get(0).auto(), false);
        again.unbind("sp:World", again.in("sp:World").get(0));
        is("taken away", new ChestBook(f).in("sp:World").size(), 0);
        Files.writeString(f, "{ not json");
        is("a damaged file starts empty", new ChestBook(f).in("sp:World").size(), 0);
    }

    private static void library() {
        String json = "{\"v\":1,\"builds\":["
                + "{\"slug\":\"village-well\",\"title\":\"Village well\",\"size\":[7,8,7],\"blocks\":125,\"categories\":[\"village\"],\"price\":null},"
                + "{\"slug\":\"big-castle\",\"title\":\"Castle\",\"size\":[50,40,50],\"blocks\":9000,\"categories\":[],\"price\":\"€2.99\"},"
                + "{\"slug\":\"../evil\",\"title\":\"x\",\"size\":[1,1,1],\"blocks\":1,\"price\":null},"
                + "{\"slug\":\"no-size\",\"title\":\"x\",\"blocks\":1,\"price\":null}, 7]}";
        List<Library.Build> b = Library.parse(json);
        is("only free, whole builds", b.size(), 1);
        is("the build", b.get(0).slug() + " " + b.get(0).blocks(), "village-well 125");
        is("search in title and kind", b.get(0).matches("VILLAGE well") && !b.get(0).matches("castle"), true);
        is("not a list", Library.parse("[]").size(), 0);
        is("a free build of the library", Library.isOurs(Path.of("s"), Library.fileOf(Path.of("s"), "hut", "0123456789abcdef")), true);
        is("another version, another file", Library.fileOf(Path.of("s"), "hut", "1123456789abcdef").equals(Library.fileOf(Path.of("s"), "hut", "0123456789abcdef")), false);
        is("a placed build of ours", Library.slugOf("https://www.mc-planner.com/schematics/hut", "hut.litematic"), "hut");
        is("its file downloaded twice", Library.slugOf("https://mc-planner.com/explore/hut/", "hut (1).litematic"), "hut");
        is("another file with its link", Library.slugOf("https://www.mc-planner.com/schematics/hut", "castle.litematic"), null);
        is("a link from elsewhere", Library.slugOf("https://evil.example/schematics/hut", "hut.litematic"), null);
        is("a link that only looks like it", Library.slugOf("https://www.mc-planner.com.evil.example/schematics/hut", "hut.litematic"), null);
        is("someone's own file", Library.isOurs(Path.of("s"), Path.of("s", "hut.litematic")), false);
        boolean threw = false;
        try {
            Library.fileOf(Path.of("x"), "../y", "0123456789abcdef");
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        is("a file name can't leave the folder", threw, true);
    }
}
