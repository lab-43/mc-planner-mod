package dev.lab43.mcplanner.mc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedDeque;

import dev.lab43.mcplanner.core.Schematic;
import dev.lab43.mcplanner.core.SchematicFiles;
import dev.lab43.mcplanner.mc.compat.FrameOut;
import dev.lab43.mcplanner.mc.compat.Ui;
import dev.lab43.mcplanner.mc.gui.LibraryScreen;
import dev.lab43.mcplanner.mc.render.Ghost;
import dev.lab43.mcplanner.mc.render.Overlay;
import dev.lab43.mcplanner.mc.render.WandGhost;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import it.unimi.dsi.fastutil.longs.LongArrayList;

/**
 * The creative wand: right-click opens the library (the player's own schematic files, and the free builds of
 * mc-planner.com), the chosen build shows as a ghost where the player points, left-click places it. Sneaking and
 * right-clicking turns it.
 *
 * <p>It is a vanilla blaze rod with a name ({@code /mcplanner wand} gives one), so the mod stays client-side: nothing is
 * registered that a server or a friend would need. Placing works in worlds the player hosts; on a server the ghost
 * shows and nothing is changed.
 */
public final class Wand {
    public static final String NAME = "MC Planner wand";
    /** how far the player can point */
    private static final double REACH = 64;
    /** how long placing may take of a server tick (a town takes a few seconds, the game keeps running) */
    private static final long SLICE_NS = 20_000_000;
    /** what undo keeps, in blocks: of one build, and of all together */
    private static final int MAX_UNDO_BLOCKS = 1_500_000, MAX_UNDO_ALL = 3_000_000;

    private final Planner planner;
    private final WandGhost ghost = new WandGhost();
    private Schematic chosen;
    private String chosenName;
    /** a build of MC Planner's: its lowest layer is the ground, which takes the ground's place */
    private boolean groundLayer;
    private int turns;
    private boolean loading;

    /** blocks to set, chunk by chunk and from the bottom up */
    private static final class Change {
        final LongArrayList pos = new LongArrayList();
        final List<BlockState> to = new ArrayList<>();
        /** what was inside a block that is set back (a chest's items, a sign's text) */
        final Map<Long, CompoundTag> inside = new HashMap<>();

        void add(long at, BlockState st) {
            pos.add(at);
            to.add(st);
        }

        int size() {
            return to.size();
        }
    }

    /** a build being placed, on the server thread only */
    private static final class Placing {
        final int world;
        final String dimension;
        final boolean isUndo;
        final String name;
        Change blocks;
        Change undo = new Change();
        int at;

        Placing(int world, String dimension, Change blocks, boolean isUndo, String name) {
            this.world = world;
            this.dimension = dimension;
            this.blocks = blocks;
            this.isUndo = isUndo;
            this.name = name;
        }
    }

    /** the server thread works them off; leaving a world empties them from the client's */
    private final Deque<Placing> queue = new ConcurrentLinkedDeque<>();
    private final Deque<Placing> undo = new ConcurrentLinkedDeque<>();
    /** which world they are for: what's left of another one is never placed */
    private volatile int world;

    Wand(Planner planner) {
        this.planner = planner;
    }

    // ------------------------------------------------------------------ the item

    static boolean isWand(ItemStack s) {
        if (!s.is(Items.BLAZE_ROD)) return false;
        Component name = s.get(DataComponents.CUSTOM_NAME);
        return name != null && NAME.equals(name.getString());
    }

    /** the wand is in the player's hand, in creative mode */
    public boolean held() {
        Player p = planner.mc.player;
        return p != null && p.isCreative() && isWand(p.getMainHandItem());
    }

    /** null: given; else why not */
    public String give() {
        Minecraft mc = planner.mc;
        if (mc.player == null || mc.gameMode == null) return "Open a world first.";
        if (!mc.player.isCreative()) return "The wand is for creative mode.";
        ItemStack s = new ItemStack(Items.BLAZE_ROD);
        s.set(DataComponents.CUSTOM_NAME, Component.literal(NAME));
        s.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        // a free place, in the hotbar when there is one: what's in the hand stays
        var inv = mc.player.getInventory();
        int slot = inv.getFreeSlot();
        if (slot < 0) return "Your inventory is full.";
        inv.setItem(slot, s);
        mc.gameMode.handleCreativeModeItemAdd(s, slot < 9 ? 36 + slot : slot);
        if (slot < 9) inv.setSelectedSlot(slot);
        return null;
    }

    // ------------------------------------------------------------------ choosing

    public Schematic chosen() {
        return chosen;
    }

    public String chosenName() {
        return chosenName;
    }

    public boolean loading() {
        return loading;
    }

    public void drop() {
        chosen = null;
        chosenName = null;
        ghost.clear();
    }

    /** Reads a file in the background; {@code done} gets null, or why not. */
    public void choose(Path file, String name, boolean ours, java.util.function.Consumer<String> done) {
        loading = true;
        planner.exec.execute(() -> {
            Schematic s = null;
            String why = null;
            try {
                if (Files.size(file) > SchematicFiles.MAX_FILE_BYTES) throw new Schematic.SchematicException(file.getFileName() + " is too big");
                s = Schematic.read(Files.readAllBytes(file), file.getFileName().toString());
            } catch (Schematic.SchematicException e) {
                why = e.getMessage();
            } catch (Exception | OutOfMemoryError e) {
                why = "Couldn't read " + file.getFileName();
            }
            Schematic read = s;
            String error = why;
            planner.main.execute(() -> {
                loading = false;
                if (read != null) {
                    chosen = read;
                    chosenName = name;
                    groundLayer = ours;
                    turns = 0;
                    ghost.clear();
                }
                done.accept(error);
            });
        });
    }

    // ------------------------------------------------------------------ clicks

    /** a left click: true when the wand took it */
    boolean attack() {
        if (!held()) return false;
        if (Ui.screen(planner.mc) != null) return false;
        if (chosen == null) say("Right-click to choose a build", ChatFormatting.GRAY);
        else place();
        return true;
    }

    /** a right click: true when the wand took it */
    boolean use() {
        if (!held()) return false;
        if (planner.mc.player.isShiftKeyDown() && chosen != null) {
            turns = (turns + 1) & 3;
            say(chosenName + " · turned", ChatFormatting.GRAY);
        } else if (Ui.screen(planner.mc) == null) {
            McPlannerClient.openLater(new LibraryScreen(null));
        }
        return true;
    }

    /** where the chosen build's box would start: centred on the pointed block; null when nothing is pointed at */
    private BlockPos spot() {
        Player p = planner.mc.player;
        if (p == null || chosen == null) return null;
        HitResult hit = p.pick(REACH, 0f, false);
        if (!(hit instanceof BlockHitResult b) || hit.getType() != HitResult.Type.BLOCK) return null;
        BlockPos at = b.getDirection() == Direction.UP && groundLayer ? b.getBlockPos() : b.getBlockPos().relative(b.getDirection());
        int w = (turns & 1) != 0 ? chosen.l : chosen.w, l = (turns & 1) != 0 ? chosen.w : chosen.l;
        return new BlockPos(at.getX() - (w - 1) / 2, at.getY(), at.getZ() - (l - 1) / 2);
    }

    private void place() {
        IntegratedServer server = planner.mc.getSingleplayerServer();
        if (server == null) {
            say("The wand places builds in worlds you host. On a server it only shows the ghost.", ChatFormatting.RED);
            return;
        }
        BlockPos at = spot();
        if (at == null) {
            say("Point at the ground", ChatFormatting.GRAY);
            return;
        }
        Schematic s = chosen;
        String name = chosenName, dimension = planner.dimension();
        int t = turns, w = world;
        say("Placing " + name + " · /mcplanner undo takes it back", ChatFormatting.GREEN);
        planner.exec.execute(() -> {
            try {
                Placing job = new Placing(w, dimension, blocksOf(s, t, at), false, name);
                server.execute(() -> queue.add(job));
            } catch (OutOfMemoryError e) {
                planner.main.execute(() -> say(name + " is too big to place", ChatFormatting.RED));
            }
        });
    }

    private static Change blocksOf(Schematic s, int turns, BlockPos at) {
        Ghost.Placement pl = new Ghost.Placement(s.w, s.l, turns, false, at.getX(), at.getY(), at.getZ());
        BlockState[] states = Ghost.states(s.palette, turns, false);
        BlockState air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        // the columns the build stands in, by chunk: their blocks, and nothing else in their air (plants, a hill in a room)
        Map<Long, List<int[]>> chunks = new LinkedHashMap<>();
        for (int z = 0; z < s.l; z++)
            for (int x = 0; x < s.w; x++) {
                boolean any = false;
                for (int y = 0; y < s.h && !any; y++) any = s.blocks[(y * s.l + z) * s.w + x] != 0;
                if (!any) continue;
                int wx = pl.worldX(x, z), wz = pl.worldZ(x, z);
                chunks.computeIfAbsent(((long) (wx >> 4) << 32) ^ ((wz >> 4) & 0xFFFFFFFFL), k -> new ArrayList<>()).add(new int[] {x, z, wx, wz});
            }
        Change out = new Change();
        for (List<int[]> columns : chunks.values())
            for (int y = 0; y < s.h; y++)
                for (int[] c : columns) {
                    int i = s.blocks[(y * s.l + c[1]) * s.w + c[0]];
                    if (i != 0 && states[i] == null) continue;
                    out.add(BlockPos.asLong(c[2], at.getY() + y, c[3]), i == 0 ? air : states[i]);
                }
        return out;
    }

    /** null: on its way; else why not */
    public String undoLast() {
        IntegratedServer server = planner.mc.getSingleplayerServer();
        if (server == null) return "Nothing to undo here.";
        int w = world;
        server.execute(() -> {
            Placing last = undo.pollLast();
            if (last == null || last.world != w) planner.main.execute(() -> say("Nothing to undo", ChatFormatting.GRAY));
            else queue.add(new Placing(w, last.dimension, last.undo, true, last.name));
        });
        return null;
    }

    /** on the server thread: a slice of what is being placed */
    void serverTick(MinecraftServer server) {
        Placing job = queue.peek();
        if (job == null) return;
        ServerLevel level = job.world == world ? BuildChests.level(server, job.dimension) : null;
        if (level == null) {
            queue.poll();
            return;
        }
        long until = System.nanoTime() + SLICE_NS;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        while (job.at < job.blocks.size()) {
            if ((job.at & 63) == 0 && System.nanoTime() > until) return;
            int k = job.at++;
            long key = job.blocks.pos.getLong(k);
            p.set(BlockPos.getX(key), BlockPos.getY(key), BlockPos.getZ(key));
            if (level.isOutsideBuildHeight(p)) continue;
            // (a chunk that isn't loaded is loaded: a build is never left half placed, or half taken back)
            BlockState now = level.getChunkAt(p).getBlockState(p), to = job.blocks.to.get(k);
            CompoundTag inside = job.blocks.inside.get(key);
            if (now == to && inside == null) continue;
            BlockPos at = p.immutable();
            BlockEntity had = level.getBlockEntity(at);
            if (!job.isUndo && job.undo != null) {
                if (job.undo.size() >= MAX_UNDO_BLOCKS) job.undo = null;
                else {
                    job.undo.add(key, now);
                    if (had != null) job.undo.inside.put(key, had.saveWithFullMetadata(level.registryAccess()));
                }
            }
            // taken out first, so it doesn't spill what's in it
            if (had != null) level.removeBlockEntity(at);
            level.setBlock(at, to, 2 | 16);
            if (inside != null) {
                BlockEntity back = BlockEntity.loadStatic(at, to, inside, level.registryAccess());
                if (back != null) level.setBlockEntity(back);
            }
        }
        queue.poll();
        job.blocks = null;
        String text = job.isUndo ? job.name + " taken back" : job.undo == null ? job.name + " placed. It's too big to take back." : job.name + " placed";
        if (!job.isUndo && job.undo != null && job.world == world) {
            undo.addLast(job);
            int all = 0;
            for (Placing q : undo) all += q.undo.size();
            while (undo.size() > 10 || (all > MAX_UNDO_ALL && undo.size() > 1)) all -= undo.pollFirst().undo.size();
        }
        planner.main.execute(() -> say(text, ChatFormatting.GREEN));
    }

    /** the world was left: nothing of it is placed or undone any more */
    void forget() {
        world++;
        queue.clear();
        undo.clear();
        drop();
    }

    // ------------------------------------------------------------------ drawing

    void draw(FrameOut ctx, Overlay overlay) {
        if (!held() || chosen == null) return;
        BlockPos at = spot();
        if (at == null) return;
        int w = (turns & 1) != 0 ? chosen.l : chosen.w, l = (turns & 1) != 0 ? chosen.w : chosen.l;
        BuildChests.box(at.getX(), at.getY(), at.getZ(), at.getX() + w, at.getY() + chosen.h, at.getZ() + l, ARGB.color(220, 123, 224, 123), 2.5f, false);
        ghost.submit(ctx, overlay, chosen, turns, at.getX(), at.getY(), at.getZ());
    }

    private void say(String text, ChatFormatting style) {
        Player p = planner.mc.player;
        if (p != null) Ui.actionBar(planner.mc.player, Component.literal(text).withStyle(style));
    }
}
