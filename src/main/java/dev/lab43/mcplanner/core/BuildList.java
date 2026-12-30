package dev.lab43.mcplanner.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** What a planned building still needs: one line per item, for the build screen and the label over its chest. */
public final class BuildList {
    private BuildList() {}

    /**
     * @param total  how many the whole building takes
     * @param placed how many stand already
     * @param have   how many are at hand (in the chest, or in the player's inventory)
     */
    public record Line(String item, String name, int total, int placed, int have) {
        /** still to place */
        public int left() {
            return Math.max(0, total - placed);
        }

        /** still to fetch */
        public int missing() {
            return Math.max(0, left() - have);
        }
    }

    /** {@code totals}: item → {total, placed}. What's most missing comes first, what's done last. */
    public static List<Line> lines(Map<String, int[]> totals, Map<String, Integer> have, Function<String, String> name) {
        List<Line> out = new ArrayList<>();
        for (Map.Entry<String, int[]> e : totals.entrySet()) {
            out.add(new Line(e.getKey(), name.apply(e.getKey()), e.getValue()[0], e.getValue()[1], have.getOrDefault(e.getKey(), 0)));
        }
        out.sort(Comparator.comparingInt(Line::missing).thenComparingInt(Line::left).reversed().thenComparing(Line::name));
        return out;
    }

    /** {@code a} and {@code b} together */
    public static Map<String, Integer> plus(Map<String, Integer> a, Map<String, Integer> b) {
        Map<String, Integer> out = new HashMap<>(a);
        b.forEach((k, n) -> out.merge(k, n, Integer::sum));
        return out;
    }

    /** where the {@code need} blocks at hand are: "on you", "in the chest", or both */
    public static String where(int need, int carried, int inChest) {
        if (inChest <= 0 || carried >= need) return "on you";
        return carried <= 0 || inChest >= need ? "in the chest" : "on you and in the chest";
    }

    /** {placed, total} over all lines */
    public static int[] progress(List<Line> lines) {
        int placed = 0, total = 0;
        for (Line l : lines) {
            placed += Math.min(l.placed(), l.total());
            total += l.total();
        }
        return new int[] {placed, total};
    }

    public static int percent(int placed, int total) {
        // never "100 %" before the last block
        return total <= 0 ? 100 : placed >= total ? 100 : Math.min(99, (int) (100L * placed / total));
    }

    /** "3 stacks + 5", "64" → "1 stack", "12" */
    public static String stacks(int n) {
        if (n < 64) return String.valueOf(n);
        int s = n / 64, r = n % 64;
        return s + (s == 1 ? " stack" : " stacks") + (r > 0 ? " + " + r : "");
    }

    /** The lines over a chest: progress, then what it still needs (at most {@code max} items, then "+ n more"). */
    public static List<String> label(String building, List<Line> lines, boolean auto, int max) {
        List<String> out = new ArrayList<>();
        int[] p = progress(lines);
        out.add(building + " · " + percent(p[0], p[1]) + " %");
        List<Line> open = new ArrayList<>();
        for (Line l : lines) if (l.left() > 0) open.add(l);
        if (open.isEmpty()) {
            out.add("Done");
            return out;
        }
        out.add((auto ? "Builds from this chest" : "Tracks this building") + " · " + p[0] + " of " + p[1]);
        int shown = 0, fetch = 0;
        for (Line l : open) if (l.missing() > 0) fetch++;
        for (Line l : open) {
            if (shown == max) break;
            if (fetch > 0 && l.missing() == 0) continue;
            out.add(l.missing() > 0 ? l.name() + ": " + l.missing() + " more" + (l.have() > 0 ? " (" + l.have() + " here)" : "") : l.name() + ": " + l.left() + " to place, all here");
            shown++;
        }
        int rest = (fetch > 0 ? fetch : open.size()) - shown;
        if (rest > 0) out.add("+ " + rest + " more");
        return out;
    }
}
