package dev.lab43.mcplanner.mc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import dev.lab43.mcplanner.core.BuildList;
import dev.lab43.mcplanner.core.ModConfig;
import dev.lab43.mcplanner.core.PlanObject;
import dev.lab43.mcplanner.mc.compat.Gfx;
import dev.lab43.mcplanner.mc.compat.Ui;
import dev.lab43.mcplanner.mc.render.Overlay;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.world.phys.Vec3;

/**
 * The small corner panel: which plan is shown (and whether it's live), where the navigation target is, and which
 * planned object you're standing in. Hidden with F1 like the rest of the HUD.
 */
public final class Hud {
    private final Planner planner;
    private final Overlay overlay;
    private PlanObject inside;
    /** the planned building looked at (else stood in), whose progress the panel shows */
    private PlanObject focus;
    /** how many lines of what it still needs */
    private static final int NEEDS = 5;
    /** how far along the view a building is looked for (blocks) */
    private static final int LOOK = 64;
    private int tick;

    public Hud(Planner planner, Overlay overlay) {
        this.planner = planner;
        this.overlay = overlay;
    }

    /** every client tick: what you're standing in (cheap, but not every frame) */
    public void tick() {
        Minecraft mc = planner.mc;
        if (mc.player == null || ++tick % 10 != 0) return;
        inside = overlay.objectAt(mc.player.getBlockX(), mc.player.getBlockZ());
        focus = planner.config.hudNeeds ? lookedAtBuilding(mc) : null;
        planner.chests.focus(focus);
    }

    /** the first planned building (one with a schematic) along the view, else the one stood in */
    private PlanObject lookedAtBuilding(Minecraft mc) {
        Vec3 eye = mc.player.getEyePosition(), dir = mc.player.getViewVector(1f);
        int lastX = Integer.MIN_VALUE, lastZ = Integer.MIN_VALUE;
        for (double d = 0; d <= LOOK; d += 0.5) {
            int x = (int) Math.floor(eye.x + dir.x * d), z = (int) Math.floor(eye.z + dir.z * d);
            if (x == lastX && z == lastZ) continue;
            lastX = x;
            lastZ = z;
            PlanObject o = overlay.objectAt(x, z);
            if (o != null && o.schematic != null && o.dimension.equals(planner.dimension())) return o;
        }
        return inside != null && inside.schematic != null ? inside : null;
    }

    public PlanObject inside() {
        return inside;
    }

    public void extract(Gfx g) {
        Minecraft mc = planner.mc;
        ModConfig c = planner.config;
        if (!c.hud || mc.player == null || Ui.hudHidden(mc)) return;
        if (Ui.debugShown(mc)) return; // F3 owns the corners
        if (planner.source() == Planner.Source.NONE) return;
        if (planner.chests.panelOpen) return; // the chest's own panel lies there, with the same numbers

        List<Line> lines = new ArrayList<>();
        String name = planner.sourceName() == null ? "Plan" : planner.sourceName();
        String state;
        int dot;
        if (planner.error() != null) {
            state = "offline";
            dot = 0xFFFF7A6B;
        } else if (planner.isOffline()) {
            state = "saved copy";
            dot = 0xFFFFC857;
        } else if (planner.source() == Planner.Source.FILE) {
            state = "file";
            dot = 0xFF9AD0FF;
        } else {
            state = planner.isPaused() ? "paused, read-only" : "live";
            dot = planner.isPaused() ? 0xFFFFC857 : 0xFF7BE07B;
        }
        lines.add(new Line("● ", dot, Texts.ellipsize(name, 28) + "  ", 0xFFFFFFFF, state + (c.overlay ? "" : " · hidden"), 0xFFA0A0A0));

        PlanObject t = planner.navTarget();
        if (t != null && t.points.length > 0) {
            Vec3 p = mc.player.position();
            double tx, tz;
            var b = t.bounds();
            tx = (b.x0() + b.x1() + 1) / 2.0;
            tz = (b.z0() + b.z1() + 1) / 2.0;
            boolean otherDim = !t.dimension.equals(planner.dimension());
            String where;
            String arrow;
            if (otherDim) {
                where = "in " + prettyDimension(t.dimension);
                arrow = "⇄ ";
            } else {
                double dx = tx - p.x, dz = tz - p.z;
                where = Texts.distance(t.distanceTo(p.x, p.z)) + " " + Texts.compass(dx, dz);
                arrow = Texts.arrow(dx, dz, mc.player.getYRot()) + " ";
            }
            lines.add(new Line(arrow, 0xFFFFE680, Texts.ellipsize(t.name, 26) + "  ", 0xFFFFE680, where, 0xFFE0E0E0));
        }
        if (inside != null && inside != focus) {
            lines.add(new Line("◆ ", 0xFF000000 | inside.color, Texts.ellipsize(inside.name, 26) + "  ", 0xFFFFFFFF,
                    inside.kind.label() + " · " + inside.status.label(), Texts.statusColor(inside.status)));
        }
        needs(lines);

        Font font = mc.font;
        int w = 0;
        for (Line l : lines) w = Math.max(w, font.width(l.a) + font.width(l.b) + font.width(l.c));
        int h = lines.size() * 11 + 5;
        int pad = 4;
        String corner = c.hudCorner == null ? "top_left" : c.hudCorner;
        int x = corner.endsWith("right") ? g.guiWidth() - w - pad * 2 - 4 : 4;
        int y = corner.startsWith("bottom") ? g.guiHeight() - h - 48 : 4;
        g.fill(x, y, x + w + pad * 2, y + h, 0x88000000);
        int ly = y + 4;
        for (Line l : lines) {
            int lx = x + pad;
            g.text(font, l.a, lx, ly, l.ac, true);
            lx += font.width(l.a);
            g.text(font, l.b, lx, ly, l.bc, true);
            lx += font.width(l.b);
            g.text(font, l.c, lx, ly, l.cc, true);
            ly += 11;
        }
    }

    /**
     * The building looked at: how much of it stands, and what it still needs, the most missing first (counting what the
     * player carries and what is in its chest), live as blocks are placed. The same numbers as its "Build it…" screen.
     */
    private void needs(List<Line> lines) {
        if (focus == null) return;
        PlanObject o = planner.object(focus.id);
        if (o == null) return;
        BuildJob j = planner.chests.job(o);
        if (j == null) {
            lines.add(new Line("▣ ", 0xFF000000 | o.color, Texts.ellipsize(o.name, 26) + "  ", 0xFFFFFFFF, "its file isn't here yet", 0xFFA0A0A0));
            return;
        }
        List<BuildList.Line> all = planner.chests.lines(j, planner.chests.atHand(o));
        Map<String, Integer> carried = planner.chests.carried();
        int[] pr = BuildList.progress(all);
        String state = !j.counted() ? "counting…" : pr[0] + " of " + pr[1] + " placed · " + BuildList.percent(pr[0], pr[1]) + " %";
        lines.add(new Line("▣ ", 0xFF000000 | o.color, Texts.ellipsize(o.name, 26) + "  ", 0xFFFFFFFF, state, pr[0] >= pr[1] && j.counted() ? 0xFF7BE07B : 0xFFE0E0E0));
        if (!j.counted()) return;
        int shown = 0, open = 0;
        for (BuildList.Line l : all) {
            if (l.left() == 0) continue;
            open++;
            if (shown == NEEDS) continue;
            shown++;
            int on = carried.getOrDefault(l.item(), 0);
            String what = l.missing() > 0 ? "get " + BuildList.stacks(l.missing()) + (l.have() > 0 ? " · " + l.have() + " " + BuildList.where(l.have(), on, l.have() - on) : "")
                    : "place " + l.left() + " · " + BuildList.where(l.left(), on, l.have() - on);
            lines.add(new Line("   ", 0, Texts.ellipsize(l.name(), 24) + "  ", 0xFFD0D0D0, what, l.missing() > 0 ? 0xFFFFC857 : 0xFF7BE07B));
        }
        if (open > shown) lines.add(new Line("   ", 0, "+ " + (open - shown) + " more  ", 0xFFA0A0A0, "J · Build it…", 0xFF808080));
    }

    static String prettyDimension(String id) {
        return switch (id) {
            case "minecraft:overworld" -> "the Overworld";
            case "minecraft:the_nether" -> "the Nether";
            case "minecraft:the_end" -> "the End";
            default -> id;
        };
    }

    private record Line(String a, int ac, String b, int bc, String c, int cc) {}
}
