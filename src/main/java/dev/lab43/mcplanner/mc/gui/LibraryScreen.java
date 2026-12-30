package dev.lab43.mcplanner.mc.gui;

import java.nio.file.Path;
import java.util.List;

import dev.lab43.mcplanner.core.Library;
import dev.lab43.mcplanner.mc.compat.Gfx;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** The wand's library: the player's own schematic files, and the free builds of mc-planner.com. */
public final class LibraryScreen extends BaseScreen {
    /** kept while the game runs: the list is asked for once, when someone first opens Marketplace */
    private static List<Library.Build> builds;
    private static List<Path> files;
    private static boolean market;
    private static String query = "";

    private EditBox search;
    private String message;
    private int messageColor = GREY;
    private boolean askingFiles, askingBuilds;

    public LibraryScreen(Screen parent) {
        super("Library", parent);
        files = null;
    }

    @Override
    protected void init() {
        int l = left(), w = panelW(), half = (w - 3) / 2;
        button((market ? "" : "● ") + "My schematics", l, 24, half, "The .litematic, .schem and .nbt files on this computer", b -> { market = false; requestRebuild(); });
        button((market ? "● " : "") + "Marketplace · free builds", l + half + 3, 24, w - half - 3, "The free builds of mc-planner.com/schematics", b -> { market = true; requestRebuild(); });
        search = new EditBox(font, l, 48, w, 18, Component.literal("Search"));
        search.setHint(Component.literal("Search…"));
        search.setValue(query);
        search.setResponder(s -> {
            query = s;
            fill();
        });
        addRenderableWidget(search);
        rows = new Rows(l, 72, w, height - 72 - 46);
        load();
        fill();
        if (p.wand.chosen() != null) button("Put it away", l, height - 26, half, "No build on the wand", b -> {
            p.wand.drop();
            onClose();
        });
        button("Done", p.wand.chosen() != null ? l + half + 3 : l + (w - 100) / 2, height - 26, p.wand.chosen() != null ? w - half - 3 : 100, b -> onClose());
    }

    private void load() {
        if (!market && files == null && !askingFiles) {
            askingFiles = true;
            p.schematics.list().whenComplete((list, t) -> p.main.execute(() -> {
                askingFiles = false;
                files = list == null ? List.of() : list;
                if (isCurrent()) fill();
            }));
        } else if (market && builds == null && !askingBuilds) {
            askingBuilds = true;
            Library.list(p.userAgent).whenComplete((list, t) -> p.main.execute(() -> {
                askingBuilds = false;
                if (list != null) builds = list;
                else {
                    message = "Couldn't reach mc-planner.com. Check your connection.";
                    messageColor = ERROR;
                }
                if (isCurrent()) fill();
            }));
        }
    }

    private void fill() {
        if (rows == null) return;
        rows.items.clear();
        rows.scroll = 0;
        String q = query.strip().toLowerCase(java.util.Locale.ROOT);
        if (market) {
            rows.empty = builds == null ? (askingBuilds ? "Getting the free builds…" : "The list couldn't be read. Open Marketplace again to try once more.") : "No free build matches that.";
            if (builds != null) for (Library.Build b : builds) {
                if (!b.matches(q)) continue;
                rows.add(new Rows.Row(0, b.title(), WHITE, b.w() + " × " + b.h() + " × " + b.l() + " · " + b.blocks() + " blocks", null, 0, () -> chooseBuild(b)));
            }
        } else {
            rows.empty = files == null ? "Looking…" : "No schematic files found. Put .litematic, .schem or .nbt files in Downloads or the schematics folder, or open Marketplace.";
            if (files != null) for (Path f : files) {
                String name = f.getFileName().toString();
                if (!q.isEmpty() && !name.toLowerCase(java.util.Locale.ROOT).contains(q)) continue;
                rows.add(new Rows.Row(0, name, WHITE, f.getParent() == null ? null : String.valueOf(f.getParent().getFileName()), null, 0, () -> take(f, name, Library.isOurs(p.schematics.folder(), f))));
            }
        }
    }

    private void chooseBuild(Library.Build b) {
        message = "Getting " + b.title() + "…";
        messageColor = GREY;
        Library.file(p.schematics.folder(), b.slug(), b.rev(), p.userAgent).whenComplete((file, t) -> p.main.execute(() -> {
            if (file != null) take(file, b.title(), true);
            else {
                message = "Couldn't get " + b.title() + ". Check your connection.";
                messageColor = ERROR;
            }
        }));
    }

    private void take(Path file, String name, boolean ours) {
        message = "Reading " + name + "…";
        messageColor = GREY;
        p.wand.choose(file, name, ours, why -> {
            if (why != null) {
                message = why;
                messageColor = ERROR;
            } else if (isCurrent()) onClose();
        });
    }

    @Override
    protected void draw(Gfx g, int mouseX, int mouseY) {
        super.draw(g, mouseX, mouseY);
        title(g, null);
        String hint = message != null ? message : "Left-click: place · sneak + right-click: turn · /mcplanner undo: take back";
        g.centeredText(font, Component.literal(Rows.clip(font, hint, panelW())), width / 2, height - 40, message != null ? messageColor : DIM);
    }
}
