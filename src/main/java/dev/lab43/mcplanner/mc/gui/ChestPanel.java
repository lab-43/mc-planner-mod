package dev.lab43.mcplanner.mc.gui;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import dev.lab43.mcplanner.core.Bounds;
import dev.lab43.mcplanner.core.BuildList;
import dev.lab43.mcplanner.core.ChestBook;
import dev.lab43.mcplanner.core.Kind;
import dev.lab43.mcplanner.core.PlanObject;
import dev.lab43.mcplanner.mc.BuildJob;
import dev.lab43.mcplanner.mc.Planner;
import dev.lab43.mcplanner.mc.Texts;
import dev.lab43.mcplanner.mc.compat.Gfx;
import dev.lab43.mcplanner.mc.compat.Hooks;
import dev.lab43.mcplanner.mc.compat.Ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;

/**
 * A chest's or a barrel's own screen, next to its slots: the planned building it stands in (or near), how much of it
 * stands and what it still needs, and "Build from this chest" / "Track with this chest" / "Stop" (owner's wish
 * 26 Nov 2026: building with a chest in one right-click and one click, instead of J → the building → Build it… →
 * Build from this chest). The same rules as the Build it… screen (BuildChests.bind): building only in worlds the player
 * hosts, tracking anywhere.
 */
public final class ChestPanel {
    /** how far from a building's outline a chest still belongs to it (blocks) */
    private static final int NEAR = 8;
    private static final int W = 160, LINES = 7;
    /** the building's lines, then the message (two lines, or three when the panel is narrow), then the buttons */
    private static final int TEXT = 16 + LINES * 10 + 4;

    private final Planner p;
    private final Screen screen;
    private final BlockPos pos;
    private final List<PlanObject> near;
    private int pick;
    private String message;
    private int messageColor = BaseScreen.GREY;
    private final List<AbstractWidget> mine = new ArrayList<>();
    private int x, y, w = W;

    /** beside a small window's chest: no room for the long words */
    private boolean narrow() {
        return w < 130;
    }

    private int messageHeight() {
        return narrow() ? 34 : 24;
    }

    private ChestPanel(Planner p, Screen screen, BlockPos pos, List<PlanObject> near) {
        this.p = p;
        this.screen = screen;
        this.pos = pos;
        this.near = near;
    }

    /** Every screen that opens: a chest's or a barrel's gets the panel when a planned building is near. */
    public static void attach(Planner p, Minecraft mc, Screen screen, int width, int height) {
        if (p == null || mc.level == null || mc.player == null) return;
        if (!(screen instanceof AbstractContainerScreen<?>) || screen instanceof InventoryScreen || screen instanceof CreativeModeInventoryScreen) return;
        BlockPos at = p.chests.lookedAt();
        if (at == null) return;
        Block b = mc.level.getBlockState(at).getBlock();
        if (!(b instanceof ChestBlock) && !(b instanceof BarrelBlock)) return;
        ChestBook.Chest bound = p.chests.chestAt(at);
        List<PlanObject> near = buildingsNear(p, at);
        if (bound != null) {
            PlanObject o = p.object(bound.object);
            if (o != null) {
                near.remove(o);
                near.add(0, o);
            }
        }
        if (near.isEmpty()) return;
        ChestPanel panel = new ChestPanel(p, screen, at, near);
        panel.layout(width, height);
        Hooks.afterScreen(screen, panel::draw);
        p.chests.panelOpen = true;
        ScreenEvents.remove(screen).register(s -> {
            p.chests.panelOpen = false;
            p.chests.watch(null);
        });
    }

    /** the planned buildings with a schematic whose outline is within NEAR blocks of the chest, the nearest first */
    private static List<PlanObject> buildingsNear(Planner p, BlockPos at) {
        List<PlanObject> out = new ArrayList<>();
        Map<PlanObject, Double> dist = new HashMap<>();
        for (PlanObject o : p.here()) {
            if (o.kind != Kind.BUILDING || o.schematic == null || o.points.length == 0) continue;
            Bounds b = o.bounds();
            double dx = Math.max(0, Math.max(b.x0() - at.getX(), at.getX() - b.x1()));
            double dz = Math.max(0, Math.max(b.z0() - at.getZ(), at.getZ() - b.z1()));
            double d = Math.hypot(dx, dz);
            if (d > NEAR) continue;
            dist.put(o, d);
            out.add(o);
        }
        out.sort(Comparator.comparingDouble(dist::get));
        return out;
    }

    private PlanObject building() {
        return near.get(Math.min(pick, near.size() - 1));
    }

    /** the panel's buttons, again after every change (the chest's state decides which) */
    private void layout(int width, int height) {
        List<AbstractWidget> widgets = Ui.widgets(screen);
        widgets.removeAll(mine);
        mine.clear();
        // left of the chest's own window (176 wide), narrower when there is less room: never over the chest's slots
        w = Math.clamp((width - 176) / 2 - 12, 90, W);
        x = Math.max(4, (width - 176) / 2 - w - 8);
        y = Math.max(4, height / 2 - 100);
        PlanObject o = building();
        p.chests.watch(o);
        ChestBook.Chest bound = p.chests.chestAt(pos);
        int by = y + TEXT + messageHeight();
        if (bound != null && bound.object.equals(o.id)) {
            add(widgets, (bound.auto() ? "Stop building" : "Stop tracking"), by, null, b -> {
                p.chests.unbind(bound);
                message = "This chest is a plain chest again.";
                messageColor = BaseScreen.GREY;
                layout(width, height);
            });
            return;
        }
        if (near.size() > 1) {
            add(widgets, (narrow() ? Texts.ellipsize(o.name, 14) : "Building: " + Texts.ellipsize(o.name, 16)) + " ▸", by, "Other planned buildings near this chest", b -> {
                pick = (pick + 1) % near.size();
                message = null;
                layout(width, height);
            });
            by += 22;
        }
        Button build = add(widgets, narrow() ? "Build from chest" : "Build from this chest", by, p.chests.hosted() ? "Blocks you put in here are placed where they go, from the bottom up" : "Only in worlds you host (singleplayer or LAN). On a server: track it.", b -> bind(true, width, height));
        build.active = p.chests.hosted();
        add(widgets, narrow() ? "Track with chest" : "Track with this chest", by + 22, "The chest shows over itself what the building still needs. Works on any server.", b -> bind(false, width, height));
    }

    private Button add(List<AbstractWidget> widgets, String label, int at, String tip, Button.OnPress press) {
        Button b = Button.builder(Component.literal(label), press).bounds(x, at, w, 20).build();
        if (tip != null) b.setTooltip(Tooltip.create(Component.literal(tip)));
        widgets.add(b);
        mine.add(b);
        return b;
    }

    private void bind(boolean auto, int width, int height) {
        String why = p.chests.bind(building(), pos, auto);
        message = why == null ? (auto ? "Put its blocks in: they're placed from the bottom up." : "The chest shows what's missing now.") : why;
        messageColor = why == null ? BaseScreen.OK : BaseScreen.ERROR;
        layout(width, height);
    }

    /** what's in the open chest, what the player carries, and what's in the building's own chest when that is another */
    private Map<String, Integer> have() {
        ChestBook.Chest here = p.chests.chestAt(pos);
        boolean own = here != null && here.object.equals(building().id);
        Map<String, Integer> out = own ? p.chests.carried() : p.chests.atHand(building());
        Minecraft mc = p.mc;
        if (mc.player == null) return out;
        for (Slot s : mc.player.containerMenu.slots) {
            if (s.container == mc.player.getInventory()) continue;
            ItemStack st = s.getItem();
            if (!st.isEmpty()) out.merge(BuildJob.idOf(st.getItem()), st.getCount(), Integer::sum);
        }
        return out;
    }

    private void draw(Gfx g) {
        Font font = p.mc.font;
        PlanObject o = building();
        int h = TEXT;
        g.fill(x - 4, y - 4, x + w + 4, y + h + (message != null ? messageHeight() - 4 : 0), 0xC0101214);
        g.text(font, Rows.clip(font, o.name, w), x, y, BaseScreen.WHITE, true);
        BuildJob j = p.chests.job(o);
        if (j == null) {
            g.text(font, Rows.clip(font, "Its schematic file isn't here yet", w), x, y + 12, BaseScreen.DIM, false);
        } else {
            List<BuildList.Line> lines = p.chests.lines(j, have());
            int[] pr = BuildList.progress(lines);
            g.text(font, Rows.clip(font, j.counted() ? pr[0] + " of " + pr[1] + " placed · " + BuildList.percent(pr[0], pr[1]) + " %" : "Counting…", w), x, y + 12, BaseScreen.GREY, false);
            int ly = y + 26, shown = 0, open = 0;
            for (BuildList.Line l : lines) {
                if (l.left() == 0) continue;
                open++;
                if (shown == LINES - 2 || !j.counted()) continue;
                shown++;
                String what = l.missing() > 0 ? "get " + BuildList.stacks(l.missing()) : "place " + l.left();
                int ww = font.width(what);
                g.text(font, Rows.clip(font, l.name(), w - ww - 4), x, ly, BaseScreen.WHITE, false);
                g.text(font, what, x + w - ww, ly, l.missing() > 0 ? BaseScreen.ACCENT : BaseScreen.OK, false);
                ly += 10;
            }
            if (j.counted() && open == 0) g.text(font, "Done", x, ly, BaseScreen.OK, false);
            else if (open > shown && j.counted()) g.text(font, "+ " + (open - shown) + (narrow() ? " more · press J" : " more · J → Build it…"), x, ly, BaseScreen.DIM, false);
        }
        if (message != null) {
            int my = y + h;
            for (net.minecraft.util.FormattedCharSequence l : font.split(Component.literal(message), w)) {
                if (my >= y + h + messageHeight() - 4) break;
                g.text(font, l, x, my, messageColor, false);
                my += 10;
            }
        }
    }
}
