package dev.lab43.mcplanner.mc;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import dev.lab43.mcplanner.core.PlanObject;
import dev.lab43.mcplanner.core.Schematic;
import dev.lab43.mcplanner.mc.render.Ghost;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * A planned schematic building as a list of blocks to place, from the bottom up: where, what, and which items each
 * takes. Never changes once made, apart from what is known to stand already.
 */
public final class BuildJob {
    /** what one block takes */
    public record Cost(Item item, int count) {}

    private static final Cost[] FREE = new Cost[0];

    public final PlanObject object;
    public final Schematic schematic;
    public final long[] pos;
    public final BlockState[] want;
    /** empty: comes with another block (a door's upper half); null: no item places it (water, fire) */
    public final Cost[][] cost;
    /** blocks that stand already, as the client sees them */
    public final BitSet built;
    /** placed by its chest, but maybe not in the client's world yet: block → until when that's believed (ms) */
    private final Map<Integer, Long> justPlaced = new HashMap<>();
    private int cursor;
    private boolean checkedOnce;

    private BuildJob(PlanObject o, Schematic s, long[] pos, BlockState[] want, Cost[][] cost) {
        this.object = o;
        this.schematic = s;
        this.pos = pos;
        this.want = want;
        this.cost = cost;
        this.built = new BitSet(pos.length);
    }

    /** null when the object has no schematic with blocks of this game */
    public static BuildJob of(PlanObject o, Schematic s) {
        var b = o.bounds();
        if (o.schematic == null || s == null || b == null) return null;
        Ghost.Placement pl = new Ghost.Placement(s.w, s.l, o.schematic.turns(), o.schematic.mirror(), b.x0(), o.y, b.z0());
        BlockState[] states = Ghost.states(s.palette, o.schematic.turns(), o.schematic.mirror());
        Cost[][] costs = new Cost[states.length][];
        for (int i = 1; i < states.length; i++) if (states[i] != null) costs[i] = costOf(states[i]);
        int n = 0;
        for (char c : s.blocks) if (c != 0 && states[c] != null) n++;
        long[] pos = new long[n];
        BlockState[] want = new BlockState[n];
        Cost[][] cost = new Cost[n][];
        int k = 0;
        for (int y = 0; y < s.h; y++)
            for (int z = 0; z < s.l; z++)
                for (int x = 0; x < s.w; x++) {
                    int i = s.blocks[(y * s.l + z) * s.w + x];
                    if (i == 0 || states[i] == null) continue;
                    pos[k] = BlockPos.asLong(pl.worldX(x, z), o.y + y, pl.worldZ(x, z));
                    want[k] = states[i];
                    cost[k++] = costs[i];
                }
        return new BuildJob(o, s, pos, want, cost);
    }

    /** the items a block takes in survival */
    static Cost[] costOf(BlockState st) {
        Block b = st.getBlock();
        if (!st.getFluidState().isEmpty() && st.getRenderShape() == RenderShape.INVISIBLE) return null;
        if (st.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && st.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) return FREE;
        if (st.hasProperty(BlockStateProperties.BED_PART) && st.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD) return FREE;
        // what a survival player can't put there with the block's own item: filled cauldrons, two-block crops, portals
        if (b == Blocks.WATER_CAULDRON || b == Blocks.LAVA_CAULDRON || b == Blocks.POWDER_SNOW_CAULDRON || b == Blocks.PITCHER_CROP || b == Blocks.END_PORTAL_FRAME) return null;
        if (b == Blocks.FARMLAND || b == Blocks.DIRT_PATH) return new Cost[] {new Cost(Items.DIRT, 1)};
        if (b instanceof FlowerPotBlock pot && pot.getPotted() != Blocks.AIR) {
            Item plant = pot.getPotted().asItem();
            return plant == Items.AIR ? new Cost[] {new Cost(Items.FLOWER_POT, 1)} : new Cost[] {new Cost(Items.FLOWER_POT, 1), new Cost(plant, 1)};
        }
        Item item = b.asItem();
        if (item == Items.AIR) return null;
        int n = 1;
        if (st.hasProperty(BlockStateProperties.SLAB_TYPE) && st.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE) n = 2;
        for (String several : SEVERAL) n = Math.max(n, number(st, several));
        if (b instanceof MultifaceBlock || b instanceof VineBlock) {
            int faces = 0;
            for (Property<?> prop : st.getProperties()) if (prop instanceof BooleanProperty f && FACES.contains(prop.getName()) && st.getValue(f)) faces++;
            n = Math.max(1, faces);
        }
        int charges = number(st, "charges");
        if (charges > 0) return new Cost[] {new Cost(item, 1), new Cost(Items.GLOWSTONE, charges)};
        return new Cost[] {new Cost(item, n)};
    }

    /** blocks of which several stand in one place, each its own item */
    private static final java.util.Set<String> SEVERAL = java.util.Set.of("candles", "pickles", "eggs", "flower_amount", "segment_amount", "layers");
    private static final java.util.Set<String> FACES = java.util.Set.of("north", "east", "south", "west", "up", "down");
    /** what grows or fills up after a block is placed: placed empty, or a plan would give more than it takes */
    private static final java.util.Set<String> EMPTY = java.util.Set.of("age", "honey_level", "level", "stage", "hatch");
    private static final java.util.Set<String> OFF = java.util.Set.of("berries", "has_book", "has_record");

    private static int number(BlockState st, String name) {
        for (Property<?> prop : st.getProperties()) if (prop instanceof IntegerProperty i && prop.getName().equals(name)) return st.getValue(i);
        return 0;
    }

    /** The state a building chest places: as planned, but not grown, filled or lit up by what it doesn't take. */
    static BlockState placed(BlockState want, boolean inWater) {
        BlockState st = want;
        for (Property<?> prop : want.getProperties()) {
            if (prop instanceof IntegerProperty i && EMPTY.contains(prop.getName())) st = st.setValue(i, java.util.Collections.min(i.getPossibleValues()));
            else if (prop instanceof BooleanProperty b && OFF.contains(prop.getName())) st = st.setValue(b, false);
            else if (prop instanceof BooleanProperty b && prop.getName().equals("waterlogged") && !inWater) st = st.setValue(b, false);
        }
        return st;
    }

    /** where a block's other half goes (a door's upper half, a bed's head), which is placed together with it; null: none */
    static BlockPos otherHalf(BlockPos p, BlockState st) {
        if (st.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) return p.above();
        if (st.hasProperty(BlockStateProperties.BED_PART)) return p.relative(st.getValue(BlockStateProperties.HORIZONTAL_FACING));
        return null;
    }

    static BlockState otherState(BlockState st) {
        return st.hasProperty(BlockStateProperties.BED_PART) ? st.setValue(BlockStateProperties.BED_PART, BedPart.HEAD)
                : st.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER);
    }

    public int size() {
        return pos.length;
    }

    /** every block was looked at once: the numbers can be trusted */
    public boolean counted() {
        return checkedOnce;
    }

    /** Looks at up to {@code budget} blocks of the client's world (in turn). */
    void check(ClientLevel level, int budget) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int k = Math.min(budget, pos.length); k > 0; k--) {
            if (cursor >= pos.length) {
                cursor = 0;
                checkedOnce = true;
            }
            int i = cursor++;
            p.set(BlockPos.getX(pos[i]), BlockPos.getY(pos[i]), BlockPos.getZ(pos[i]));
            // a chunk that isn't here says nothing: what was known stays
            if (!level.hasChunk(p.getX() >> 4, p.getZ() >> 4)) continue;
            boolean stands = Ghost.matches(level.getBlockState(p), want[i]);
            if (!justPlaced.isEmpty() && justPlaced.containsKey(i)) {
                if (!stands && System.currentTimeMillis() < justPlaced.get(i)) continue;
                justPlaced.remove(i);
            }
            if (stands != built.get(i)) {
                built.set(i, stands);
                changed = true;
            }
        }
        if (cursor >= pos.length) checkedOnce = true;
    }

    /**
     * Its chest placed this block: counted at once, together with the chest it was taken from (else the building seems to
     * need one more for a moment).
     */
    void placed(int i) {
        justPlaced.put(i, System.currentTimeMillis() + 3000);
        if (built.get(i)) return;
        built.set(i);
        if (totals == null || cost[i] == null) return;
        for (Cost c : cost[i]) {
            int[] t = totals.get(idOf(c.item()));
            if (t != null) t[1] += c.count();
        }
    }

    private Map<String, int[]> totals;
    private long totalsAt;
    private boolean changed = true;

    /** item → {needed in all, already placed}; counted again when blocks changed, at most twice a second */
    public Map<String, int[]> totals() {
        long now = System.currentTimeMillis();
        if (totals != null && (!changed || now - totalsAt < 500)) return totals;
        totalsAt = now;
        changed = false;
        return totals = count();
    }

    private Map<String, int[]> count() {
        Map<Item, int[]> per = new LinkedHashMap<>();
        for (int i = 0; i < pos.length; i++) {
            if (cost[i] == null) continue;
            for (Cost c : cost[i]) {
                int[] t = per.computeIfAbsent(c.item(), x -> new int[2]);
                t[0] += c.count();
                if (built.get(i)) t[1] += c.count();
            }
        }
        Map<String, int[]> out = new HashMap<>();
        per.forEach((item, t) -> out.put(idOf(item), t));
        return out;
    }

    /** the nearest places where this item is still missing */
    public List<BlockPos> missing(String item, double x, double y, double z, int max) {
        java.util.Comparator<BlockPos> near = java.util.Comparator.comparingDouble(p -> (p.getX() + 0.5 - x) * (p.getX() + 0.5 - x) + (p.getY() + 0.5 - y) * (p.getY() + 0.5 - y) + (p.getZ() + 0.5 - z) * (p.getZ() + 0.5 - z));
        // the farthest of the nearest on top
        java.util.PriorityQueue<BlockPos> best = new java.util.PriorityQueue<>(near.reversed());
        Map<Cost[], Boolean> is = new java.util.IdentityHashMap<>();
        for (int i = 0; i < pos.length; i++) {
            if (cost[i] == null || cost[i].length == 0 || built.get(i)) continue;
            if (!is.computeIfAbsent(cost[i], cs -> {
                for (Cost c : cs) if (idOf(c.item()).equals(item)) return true;
                return false;
            })) continue;
            best.add(BlockPos.of(pos[i]));
            if (best.size() > max) best.poll();
        }
        List<BlockPos> out = new ArrayList<>(best);
        out.sort(near);
        return out;
    }

    public static String idOf(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    public static String nameOf(String id) {
        try {
            Item item = BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.Identifier.parse(id)).orElse(null);
            return item == null ? id : new ItemStack(item).getHoverName().getString();
        } catch (RuntimeException e) {
            return id;
        }
    }
}
