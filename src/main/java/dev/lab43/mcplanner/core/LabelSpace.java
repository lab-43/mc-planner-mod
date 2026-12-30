package dev.lab43.mcplanner.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Where a frame's labels are on the screen, so that none lies over another: each new one moves up until it has room.
 * Units are the screen's, up is plus; a label is its anchor (x, y), half its width, and its top and bottom from y.
 */
public final class LabelSpace {
    /** a label moves up by at most this many times its own height */
    private static final double MOST = 3;

    private record Box(double x0, double x1, double y0, double y1) {}

    private final List<Box> taken = new ArrayList<>();

    /** This place is taken, whatever is there. */
    public void take(double x, double y, double halfW, double top, double bottom) {
        taken.add(new Box(x - halfW, x + halfW, y + bottom, y + top));
    }

    /**
     * Finds room for a label and takes it.
     *
     * @param always it is shown in any case: without room it stays where it is
     * @return how far up it moves; NaN when there is no room for it
     */
    public double place(double x, double y, double halfW, double top, double bottom, boolean always) {
        double lift = 0;
        // each round clears at least one box for good: it only ever moves up
        for (int round = 0; round <= taken.size(); round++) {
            double need = lift;
            for (Box b : taken) {
                boolean over = x - halfW < b.x1 && x + halfW > b.x0 && y + bottom + lift < b.y1 - 1e-9 && y + top + lift > b.y0 + 1e-9;
                if (over) need = Math.max(need, b.y1 - (y + bottom));
            }
            if (need == lift) {
                take(x, y + lift, halfW, top, bottom);
                return lift;
            }
            lift = need;
            if (lift > MOST * (top - bottom)) break;
        }
        if (!always) return Double.NaN;
        take(x, y, halfW, top, bottom);
        return 0;
    }
}
