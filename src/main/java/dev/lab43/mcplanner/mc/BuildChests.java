package dev.lab43.mcplanner.mc;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import dev.lab43.mcplanner.core.BuildList;
import dev.lab43.mcplanner.core.ChestBook;
import dev.lab43.mcplanner.core.PlanObject;
import dev.lab43.mcplanner.mc.compat.Blocks;
import dev.lab43.mcplanner.mc.render.Ghost;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.ARGB;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Building a planned schematic in survival: what it still needs, and a chest that belongs to it.
 *
 * <ul>
 *   <li>A <b>tracking chest</b> shows over itself what the building still needs, counting what stands and what's in the
 *       chest. It works on any server (there, the mod knows the chest's contents from the last time it was opened).</li>
 *   <li>A <b>building chest</b> also builds: it takes the blocks out of the chest and places them where they go, a few a
 *       second, from the bottom up. Only in worlds the player hosts (singleplayer, LAN): the mod is client-side, and on a
 *       server it never places anything.</li>
 * </ul>
 */
public final class BuildChests {
    /** blocks a building chest looks at per try, and how often it tries (ticks) */
    private static final int LOOK = 4000, EVERY = 3;
    private static final double LABEL_RANGE = 24;

    private final Planner planner;
    private final ChestBook book;
    private final Map<String, BuildJob> jobs = new HashMap<>();
    /** the item whose places are marked in the world ("show me where"), of which object */
    private String markObject, markItem;
    private List<BlockPos> marks = List.of();
    private int tick;
    private Map<String, List<String>> labels = new HashMap<>();
    /** the block the player was looking at when a container opened */
    private BlockPos opened;
    private boolean wasOpen;

    /** for the server thread: the building chests, and the chests whose contents are wanted */
    private record Work(ChestBook.Chest chest, BuildJob job, boolean auto, int[] cursor) {}

    private volatile List<Work> work = List.of();

    BuildChests(Planner planner) {
        this.planner = planner;
        this.book = new ChestBook(planner.gameDir.resolve("config").resolve("mcplanner-chests.json"));
    }

    // ------------------------------------------------------------------ what a building needs

    /** The building's blocks (made once its file is here); null without them. */
    public BuildJob job(PlanObject o) {
        if (o == null || o.schematic == null) return null;
        Schematics.Entry e = planner.schematics.get(o.schematic);
        if (e == null || e.state != Schematics.State.READY || e.data == null) return null;
        BuildJob j = jobs.get(o.id);
        if (j != null && j.schematic == e.data && j.object.y == o.y && java.util.Arrays.deepEquals(j.object.points, o.points)
                && j.object.schematic.turns() == o.schematic.turns() && j.object.schematic.mirror() == o.schematic.mirror()) return j;
        j = BuildJob.of(o, e.data);
        if (j == null) return null;
        jobs.put(o.id, j);
        return j;
    }

    public List<BuildList.Line> lines(BuildJob j, Map<String, Integer> have) {
        return BuildList.lines(j.totals(), have, BuildJob::nameOf);
    }

    /** what the player carries */
    public Map<String, Integer> carried() {
        Map<String, Integer> out = new HashMap<>();
        Player p = planner.mc.player;
        if (p == null) return out;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) add(out, p.getInventory().getItem(i));
        return out;
    }

    /** what's there for this building: what the player carries, and what's in its chest */
    public Map<String, Integer> atHand(PlanObject o) {
        ChestBook.Chest c = o == null ? null : chestOf(o);
        return c == null ? carried() : BuildList.plus(carried(), c.stock);
    }

    private static void add(Map<String, Integer> to, ItemStack s) {
        if (!s.isEmpty()) to.merge(BuildJob.idOf(s.getItem()), s.getCount(), Integer::sum);
    }

    /** Marks where an item still goes (the same again: no marks). */
    public void mark(PlanObject o, String item) {
        boolean off = o == null || (o.id.equals(markObject) && item.equals(markItem));
        markObject = off ? null : o.id;
        markItem = off ? null : item;
        marks = List.of();
    }

    public boolean marked(PlanObject o, String item) {
        return o.id.equals(markObject) && item.equals(markItem);
    }

    // ------------------------------------------------------------------ chests

    public ChestBook.Chest chestOf(PlanObject o) {
        return book.of(planner.worldKey(), o.id);
    }

    /** the container the player looks at, or null */
    public BlockPos lookedAt() {
        Minecraft mc = planner.mc;
        if (mc.level == null || mc.player == null) return null;
        HitResult hit = mc.player.pick(6, 0f, false);
        if (!(hit instanceof BlockHitResult b) || hit.getType() != HitResult.Type.BLOCK) return null;
        return mc.level.getBlockEntity(b.getBlockPos()) instanceof Container ? b.getBlockPos() : null;
    }

    /** the chest or barrel at this place that belongs to a building (either half of a double chest), or null */
    public ChestBook.Chest chestAt(BlockPos at) {
        if (planner.worldKey() == null || planner.mc.level == null || at == null) return null;
        ChestBook.Chest c = book.at(planner.worldKey(), planner.dimension(), at.getX(), at.getY(), at.getZ());
        if (c != null) return c;
        BlockState s = planner.mc.level.getBlockState(at);
        if (s.getBlock() instanceof ChestBlock && s.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            BlockPos o = at.relative(ChestBlock.getConnectedDirection(s));
            return book.at(planner.worldKey(), planner.dimension(), o.getX(), o.getY(), o.getZ());
        }
        return null;
    }

    /** null: done; else why not */
    public String bind(PlanObject o, BlockPos chest, boolean auto) {
        if (planner.worldKey() == null || planner.mc.level == null) return "Open a world first.";
        if (chest == null) return "Look at a chest or a barrel, then open this again.";
        if (auto && !hosted()) return "A chest can only build in worlds you host (singleplayer or LAN). On a server it can track.";
        if (job(o) == null) return "The schematic file isn't on this computer yet.";
        book.bind(planner.worldKey(), planner.dimension(), chest.getX(), chest.getY(), chest.getZ(), o.id, auto ? ChestBook.AUTO : ChestBook.TRACK);
        refreshWork();
        return null;
    }

    public void unbind(ChestBook.Chest c) {
        book.unbind(planner.worldKey(), c);
        refreshWork();
    }

    /** the player hosts this world: blocks can be placed in it */
    public boolean hosted() {
        return planner.mc.getSingleplayerServer() != null;
    }

    /** the world was left */
    void forget() {
        work = List.of();
        jobs.clear();
        labels = new HashMap<>();
        mark(null, null);
    }

    private void refreshWork() {
        List<Work> next = new ArrayList<>();
        for (ChestBook.Chest c : book.in(planner.worldKey())) {
            BuildJob j = job(planner.object(c.object));
            int[] cursor = {0};
            for (Work w : work) if (w.chest() == c && w.job() == j) cursor = w.cursor();
            next.add(new Work(c, j, c.auto() && j != null, cursor));
        }
        work = List.copyOf(next);
    }

    // ------------------------------------------------------------------ every client tick

    void tick() {
        Minecraft mc = planner.mc;
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            work = List.of();
            return;
        }
        watchContainers(mc);
        tick++;
        List<ChestBook.Chest> chests = book.in(planner.worldKey());
        // look at the buildings someone works on: the chests', the marked one, the one that's navigated to
        java.util.Set<String> active = new java.util.LinkedHashSet<>();
        for (ChestBook.Chest c : chests) if (c.dimension.equals(planner.dimension())) active.add(c.object);
        if (markObject != null) active.add(markObject);
        if (watched != null) active.add(watched);
        if (focused != null) active.add(focused);
        for (String id : active) {
            PlanObject o = planner.object(id);
            if (o == null || !o.dimension.equals(planner.dimension())) continue;
            BuildJob j = job(o);
            if (j != null) j.check(level, Math.max(400, 4000 / Math.max(1, active.size())));
        }
        if (tick % 20 == 0) refreshWork();
        if (tick % 10 == 0) {
            Map<String, List<String>> next = new HashMap<>();
            for (ChestBook.Chest c : chests) {
                if (!c.dimension.equals(planner.dimension())) continue;
                PlanObject o = planner.object(c.object);
                BuildJob j = job(o);
                if (j == null) continue;
                next.put(c.object, BuildList.label(Texts.ellipsize(o.name, 30), lines(j, Map.copyOf(c.stock)), c.auto(), 6));
            }
            labels = next;
            PlanObject m = planner.object(markObject);
            BuildJob j = m != null && m.dimension.equals(planner.dimension()) ? job(m) : null;
            marks = j == null ? List.of() : j.missing(markItem, mc.player.getX(), mc.player.getY(), mc.player.getZ(), 40);
        }
    }

    /** a chest's own panel is open (ChestPanel) */
    public boolean panelOpen;
    private String watched;
    /** the building the HUD shows (the one looked at or stood in) */
    private String focused;

    /** the HUD shows this building: keep counting it (null: none) */
    public void focus(PlanObject o) {
        focused = o == null ? null : o.id;
    }

    /** the build screen is open on this object: keep counting it (null: closed) */
    public void watch(PlanObject o) {
        watched = o == null ? null : o.id;
    }

    /** On a server the contents of a chest are known only while it's open: remembered then. */
    private void watchContainers(Minecraft mc) {
        boolean open = mc.player.containerMenu != mc.player.inventoryMenu;
        if (open && !wasOpen) opened = lookedAt();
        wasOpen = open;
        if (!open || opened == null || hosted() || tick % 5 != 0) return;
        ChestBook.Chest c = book.at(planner.worldKey(), planner.dimension(), opened.getX(), opened.getY(), opened.getZ());
        if (c == null) {
            // the other half of a double chest
            BlockState s = mc.level.getBlockState(opened);
            if (s.getBlock() instanceof ChestBlock && s.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
                BlockPos o = opened.relative(ChestBlock.getConnectedDirection(s));
                c = book.at(planner.worldKey(), planner.dimension(), o.getX(), o.getY(), o.getZ());
            }
        }
        if (c == null) return;
        Map<String, Integer> seen = new HashMap<>();
        for (Slot s : mc.player.containerMenu.slots) if (s.container != mc.player.getInventory()) add(seen, s.getItem());
        if (!seen.equals(c.stock)) {
            c.stock = seen;
            book.save();
        }
    }

    // ------------------------------------------------------------------ the server's tick (worlds the player hosts)

    void serverTick(MinecraftServer server) {
        if (!(server instanceof IntegratedServer)) return;
        int t = server.getTickCount();
        for (Work w : work) {
            ServerLevel level = level(server, w.chest().dimension);
            BlockPos at = new BlockPos(w.chest().x, w.chest().y, w.chest().z);
            if (level == null || !level.isLoaded(at)) continue;
            boolean count = t % 10 == 0, build = w.auto() && t % EVERY == 0;
            if (!count && !build) continue;
            Container c = HopperBlockEntity.getContainerAt(level, at);
            if (c == null) {
                // broken or taken away: nothing in it
                if (count) planner.main.execute(() -> w.chest().stock = new HashMap<>());
                continue;
            }
            if (build) buildOne(level, c, w);
            if (count) {
                Map<String, Integer> stock = new LinkedHashMap<>();
                for (int i = 0; i < c.getContainerSize(); i++) add(stock, c.getItem(i));
                planner.main.execute(() -> w.chest().stock = stock);
            }
        }
    }

    static ServerLevel level(MinecraftServer server, String dimension) {
        for (ServerLevel l : server.getAllLevels()) if (l.dimension().identifier().toString().equals(dimension)) return l;
        return null;
    }

    /** Takes one block out of the chest and puts it where it goes. */
    private void buildOne(ServerLevel level, Container chest, Work w) {
        BuildJob j = w.job();
        Map<Item, Integer> have = new HashMap<>();
        for (int i = 0; i < chest.getContainerSize(); i++) {
            ItemStack s = chest.getItem(i);
            // a named or filled item is someone's own: only plain ones are used
            if (!s.isEmpty() && s.getComponentsPatch().isEmpty()) have.merge(s.getItem(), s.getCount(), Integer::sum);
        }
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int k = Math.min(LOOK, j.size()); k > 0; k--) {
            if (w.cursor()[0] >= j.size()) w.cursor()[0] = 0;
            int i = w.cursor()[0]++;
            BuildJob.Cost[] cost = j.cost[i];
            if (cost == null) continue;
            p.set(BlockPos.getX(j.pos[i]), BlockPos.getY(j.pos[i]), BlockPos.getZ(j.pos[i]));
            if (p.getX() == w.chest().x && p.getY() == w.chest().y && p.getZ() == w.chest().z) continue;
            if (!level.isLoaded(p) || level.isOutsideBuildHeight(p)) continue;
            BlockState now = level.getBlockState(p);
            // never through something that stands there: the player clears the place
            if (Ghost.matches(now, j.want[i]) || !(now.isAir() || now.canBeReplaced()) || level.getBlockEntity(p) != null) continue;
            // (the upper half of a door or a bed's head comes with its other half, never alone)
            if (cost.length == 0) continue;
            // sand and the like would fall: only on something
            if (j.want[i].getBlock() instanceof FallingBlock && FallingBlock.isFree(level.getBlockState(p.below()))) continue;
            BlockState put = BuildJob.placed(j.want[i], now.getFluidState().is(FluidTags.WATER) && now.getFluidState().isSource());
            BlockPos other = BuildJob.otherHalf(p.immutable(), put);
            if (other != null && !free(level, other, w, put)) continue;
            boolean can = true;
            for (BuildJob.Cost c : cost) if (have.getOrDefault(c.item(), 0) < c.count()) can = false;
            if (!can) continue;
            if (!level.getEntitiesOfClass(Player.class, new AABB(p)).isEmpty() && Blocks.blocksMotion(j.want[i])) continue;
            for (BuildJob.Cost c : cost) take(chest, c.item(), c.count());
            chest.setChanged();
            BlockPos at = p.immutable();
            // tell the players, without neighbours dropping what isn't held up yet (a torch before its wall)
            level.setBlock(at, put, 2 | 16);
            planner.main.execute(() -> j.placed(i));
            if (other != null) level.setBlock(other, BuildJob.otherState(put), 2 | 16);
            Blocks.playPlaced(level, at, j.want[i]);
            return;
        }
    }

    /** a block's other half has room here */
    private static boolean free(ServerLevel level, BlockPos at, Work w, BlockState put) {
        if (at.getX() == w.chest().x && at.getY() == w.chest().y && at.getZ() == w.chest().z) return false;
        if (!level.isLoaded(at) || level.isOutsideBuildHeight(at)) return false;
        BlockState now = level.getBlockState(at);
        if (!(now.isAir() || now.canBeReplaced()) || level.getBlockEntity(at) != null) return false;
        return !Blocks.blocksMotion(put) || level.getEntitiesOfClass(Player.class, new AABB(at)).isEmpty();
    }

    private static void take(Container c, Item item, int count) {
        for (int i = 0; i < c.getContainerSize() && count > 0; i++) {
            ItemStack s = c.getItem(i);
            if (s.isEmpty() || s.getItem() != item || !s.getComponentsPatch().isEmpty()) continue;
            int n = Math.min(count, s.getCount());
            c.removeItem(i, n);
            count -= n;
        }
    }

    // ------------------------------------------------------------------ drawing

    /** a chest's label: where its lowest line goes, and its lines from the top */
    public record Label(Vec3 at, List<String> lines) {}

    /** the labels over the chests near enough to read (the overlay draws them, and keeps its own clear of them) */
    public List<Label> labels(Vec3 eye) {
        List<Label> out = new ArrayList<>();
        for (ChestBook.Chest c : book.in(planner.worldKey())) {
            if (!c.dimension.equals(planner.dimension())) continue;
            List<String> lines = labels.get(c.object);
            Vec3 top = new Vec3(c.x + 0.5, c.y + 1.35, c.z + 0.5);
            if (lines == null || top.distanceTo(eye) > LABEL_RANGE) continue;
            // broken, or remembered from an older world of the same name: no text over nothing
            if (planner.mc.level == null || !(planner.mc.level.getBlockEntity(new BlockPos(c.x, c.y, c.z)) instanceof Container)) continue;
            out.add(new Label(top, lines));
        }
        return out;
    }

    /** right before Minecraft collects the frame's gizmos: the marked places */
    void draw() {
        Minecraft mc = planner.mc;
        if (mc.player == null || !planner.config.overlay) return;
        int col = ARGB.color(230, 255, 200, 87);
        for (BlockPos p : marks) box(p.getX(), p.getY(), p.getZ(), p.getX() + 1, p.getY() + 1, p.getZ() + 1, col, 2f, true);
    }

    /** the edges of a box */
    static void box(double x0, double y0, double z0, double x1, double y1, double z1, int color, float width, boolean onTop) {
        Vec3[] v = {
                new Vec3(x0, y0, z0), new Vec3(x1, y0, z0), new Vec3(x1, y0, z1), new Vec3(x0, y0, z1),
                new Vec3(x0, y1, z0), new Vec3(x1, y1, z0), new Vec3(x1, y1, z1), new Vec3(x0, y1, z1)};
        int[][] e = {{0, 1}, {1, 2}, {2, 3}, {3, 0}, {4, 5}, {5, 6}, {6, 7}, {7, 4}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};
        for (int[] q : e) {
            var g = Gizmos.line(v[q[0]], v[q[1]], color, width);
            if (onTop) g.setAlwaysOnTop();
        }
    }
}
