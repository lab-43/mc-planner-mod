package dev.lab43.mcplanner.mc.gui;

import java.util.List;
import java.util.Map;

import dev.lab43.mcplanner.core.BuildList;
import dev.lab43.mcplanner.core.ChestBook;
import dev.lab43.mcplanner.core.PlanObject;
import dev.lab43.mcplanner.mc.BuildJob;
import dev.lab43.mcplanner.mc.compat.Gfx;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;

/** A planned building in survival: what it still needs (click a line: where it goes), and its chest. */
public final class BuildScreen extends BaseScreen {
    private final String id;
    private final BlockPos looked;
    private String message;
    private int messageColor = GREY;
    private int ticks;

    public BuildScreen(Screen parent, String id) {
        super("Build it", parent);
        this.id = id;
        this.looked = p.chests.lookedAt();
    }

    @Override
    protected void init() {
        PlanObject o = p.object(id);
        p.chests.watch(o);
        int l = left(), w = panelW();
        rows = new Rows(l, 48, w, height - 48 - 92);
        fill();
        ChestBook.Chest c = o == null ? null : p.chests.chestOf(o);
        int half = (w - 3) / 2;
        var track = button("Track with this chest", l, height - 74, half, "The chest you look at shows over itself what this building still needs. Works on any server.", b -> bind(false));
        var auto = button("Build from this chest", l + half + 3, height - 74, w - half - 3,
                p.chests.hosted() ? "Blocks you put into the chest you look at are placed where they go, from the bottom up" : "Only in worlds you host (singleplayer or LAN)", b -> bind(true));
        track.active = o != null && looked != null;
        auto.active = o != null && looked != null && p.chests.hosted();
        if (c != null) {
            button((c.auto() ? "Stop building" : "Stop tracking") + " · chest at " + c.x + " " + c.y + " " + c.z, l, height - 50, w, b -> {
                p.chests.unbind(c);
                requestRebuild();
            });
        }
        button("Back", l + (w - 100) / 2, height - 26, 100, b -> onClose());
    }

    private void bind(boolean auto) {
        String why = p.chests.bind(p.object(id), looked, auto);
        message = why == null ? (auto ? "Fill the chest: it builds from it now." : "The chest shows what's missing now.") : why;
        messageColor = why == null ? OK : ERROR;
        requestRebuild();
    }

    private void fill() {
        PlanObject o = p.object(id);
        BuildJob j = p.chests.job(o);
        rows.items.clear();
        if (j == null) {
            rows.empty = "The schematic file isn't on this computer yet: put it in Downloads or the schematics folder.";
            return;
        }
        Map<String, Integer> carried = p.chests.carried();
        boolean chest = p.chests.chestOf(o) != null;
        for (BuildList.Line line : p.chests.lines(j, p.chests.atHand(o))) {
            boolean done = line.left() == 0, on = p.chests.marked(o, line.item());
            int mine = carried.getOrDefault(line.item(), 0);
            String detail = done ? "all " + BuildList.stacks(line.total()) + " placed"
                    : line.placed() + " of " + line.total() + " placed · you carry " + mine + (chest ? " · " + (line.have() - mine) + " in the chest" : "") + (on ? " · shown in the world" : " · click: where it goes");
            rows.add(new Rows.Row(on ? ACCENT : 0, line.name(), done ? DIM : WHITE, detail, done ? "✔" : line.missing() > 0 ? "get " + BuildList.stacks(line.missing()) : "place " + line.left(),
                    done ? OK : line.missing() > 0 ? ACCENT : OK, done ? null : () -> {
                        p.chests.mark(o, line.item());
                        fill();
                    }));
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (++ticks % 20 == 0 && rows != null) {
            double keep = rows.scroll;
            fill();
            rows.scroll = keep;
        }
    }

    @Override
    public void removed() {
        p.chests.watch(null);
        super.removed();
    }

    @Override
    protected void draw(Gfx g, int mouseX, int mouseY) {
        super.draw(g, mouseX, mouseY);
        PlanObject o = p.object(id);
        BuildJob j = p.chests.job(o);
        title(g, o == null ? null : Rows.clip(font, o.name, panelW()));
        if (j != null) {
            int[] pr = BuildList.progress(p.chests.lines(j, Map.of()));
            String text = j.counted() ? pr[0] + " of " + pr[1] + " blocks placed · " + BuildList.percent(pr[0], pr[1]) + " %" : "Counting…";
            g.centeredText(font, net.minecraft.network.chat.Component.literal(text), width / 2, 34, GREY);
        }
        String hint = message != null ? message : looked == null ? "Look at a chest or a barrel before you open this, to use it for this building." : null;
        if (hint != null) g.centeredText(font, net.minecraft.network.chat.Component.literal(Rows.clip(font, hint, panelW())), width / 2, height - 87, message != null ? messageColor : DIM);
    }
}
