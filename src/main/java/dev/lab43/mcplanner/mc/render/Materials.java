package dev.lab43.mcplanner.mc.render;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import dev.lab43.mcplanner.mc.Planner;
import dev.lab43.mcplanner.mc.compat.Models;
import dev.lab43.mcplanner.mc.compat.Quad;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.FluidState;

/**
 * The block textures of plan materials ("minecraft:gravel" → its top and side texture in the block atlas), picked the
 * same way as the web app does (packages/assets catalog.ts {@code blockMaterial}): the highest flat face is the top,
 * the most northern upright one the side; crops are shown fully grown, logs upright; water and lava use their still
 * texture; see-through plants get farmland (or grass, soul sand) under them. Biome tints (grass, leaves, water) come
 * from the world where the object is. Works for modded blocks too — whatever the game has loaded.
 *
 * <p>Only used on the render thread. The lookups are cached until the resources reload (new atlas → new coordinates;
 * {@link #generation()} changes so the overlay rebuilds its meshes).
 */
final class Materials {
    private final Minecraft mc;
    private final Map<String, Optional<Resolved>> cache = new HashMap<>();
    private Object loaded;
    private Models models;
    private int generation;
    /** the block atlas texture (where stone's texture is) */
    private Identifier atlas = Identifier.withDefaultNamespace("textures/atlas/blocks.png");

    /** one texture of a block and how to tint it ({@code fluid}: with the fluid's colour) */
    private record Face(TextureAtlasSprite sprite, BlockState state, int tint, FluidState fluid) {}

    private record Resolved(Face top, Face side, Face under) {}

    Materials(Minecraft mc) {
        this.mc = mc;
    }

    /** changes whenever the textures were reloaded (resource packs) */
    int generation() {
        return generation;
    }

    /** the texture all block textures are on (for the render type) */
    Identifier atlas() {
        return atlas;
    }

    /** Once per frame before {@link #paint}: notices a resource reload. */
    void check() {
        Object now = Models.loaded(mc);
        if (now != loaded) {
            loaded = now;
            models = new Models(mc);
            cache.clear();
            generation++;
            try {
                atlas = models.atlas();
            } catch (RuntimeException e) {
                Planner.LOG.warn("MC Planner: couldn't find the block atlas", e);
                Planner.noteError("textures: the block atlas", e);
            }
        }
    }

    /** The paint for this frame: block textures (if {@code textures}) and the light of {@code level}. */
    Paint paint(ClientLevel level, boolean textures) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        return new Paint() {
            @Override
            public Look look(String material, int x, int y, int z) {
                if (!textures || material == null || material.isBlank()) return null;
                Resolved r = resolve(material.strip(), 0);
                if (r == null) return null;
                pos.set(x, y, z);
                return new Look(skin(r.top(), level, pos), skin(r.side(), level, pos), r.under() == null ? null : skin(r.under(), level, pos));
            }

            @Override
            public int light(int x, int y, int z) {
                pos.set(x, y, z);
                return Models.light(level.getBrightness(LightLayer.BLOCK, pos), 15);
            }
        };
    }

    private Paint.Skin skin(Face f, ClientLevel level, BlockPos pos) {
        TextureAtlasSprite s = f.sprite();
        int rgb = 0xFFFFFF;
        try {
            if (f.fluid() != null) rgb = models.fluidTint(f.state(), f.fluid(), level, pos);
            else if (f.tint() >= 0) rgb = models.tint(f.state(), f.tint(), level, pos);
        } catch (RuntimeException e) { // a modded tint that needs more than a level and a position
            rgb = 0xFFFFFF;
        }
        return new Paint.Skin(s.getU0(), s.getV0(), s.getU1(), s.getV1(), rgb & 0xFFFFFF);
    }

    private Resolved resolve(String id, int depth) {
        Optional<Resolved> hit = cache.get(id);
        if (hit != null) return hit.orElse(null);
        Resolved r = null;
        try {
            r = load(id, depth);
        } catch (RuntimeException e) {
            Planner.LOG.warn("MC Planner: couldn't read the textures of {}", id, e);
            Planner.noteError("textures: a block", e);
        }
        cache.put(id, Optional.ofNullable(r));
        return r;
    }

    private Resolved load(String id, int depth) {
        Identifier key;
        try {
            key = Identifier.parse(id.indexOf(':') < 0 ? "minecraft:" + id : id);
        } catch (RuntimeException e) {
            return null;
        }
        Block block = BuiltInRegistries.BLOCK.getOptional(key).orElse(null);
        if (block == null) return null;
        BlockState state = shownState(block.defaultBlockState());
        if (state.isAir()) return null;

        // water, lava (and modded fluids): the still texture
        FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty() && state.getRenderShape() == RenderShape.INVISIBLE) {
            TextureAtlasSprite still = models.still(fluid);
            if (!onBlockAtlas(still)) return null;
            Face f = new Face(still, state, -1, fluid);
            return new Resolved(f, f, null);
        }

        List<List<Quad>> faces = new ArrayList<>();
        for (int d = 0; d < 7; d++) faces.add(new ArrayList<>());
        if (!models.faces(state, RandomSource.create(42L), faces)) return null;
        List<Quad> quads = new ArrayList<>();
        for (List<Quad> l : faces) quads.addAll(l);
        quads.removeIf(q -> !onBlockAtlas(q.sprite()));
        if (quads.isEmpty()) { // no faces (block entities like chests): the particle texture
            TextureAtlasSprite p = models.particle(state);
            if (!onBlockAtlas(p)) return null;
            Face f = new Face(p, state, -1, null);
            return new Resolved(f, f, null);
        }

        // flat quads by axis: the highest horizontal one is the top, the most northern upright one the side
        List<Quad> tops = flat(quads, 1), sides = flat(quads, 2), sidesX = flat(quads, 0);
        tops.sort(Comparator.<Quad>comparingDouble(q -> -q.pos()[1]).thenComparingDouble(q -> -area(q)));
        sides.sort(Comparator.<Quad>comparingDouble(q -> q.pos()[2]).thenComparingDouble(q -> -area(q)));
        sidesX.sort(Comparator.<Quad>comparingDouble(q -> -area(q)));
        List<Quad> byArea = new ArrayList<>(quads);
        byArea.sort(Comparator.<Quad>comparingDouble(q -> -area(q)));
        Quad up = tops.isEmpty() ? byArea.get(0) : tops.get(0);
        Quad side = !sides.isEmpty() ? sides.get(0) : !sidesX.isEmpty() ? sidesX.get(0) : up;

        // plants (no top face, see-through texture) stand on something: crops on farmland, nether wart on soul sand
        Face under = null;
        if (tops.isEmpty() && Models.seeThrough(state, up.sprite()) && depth == 0) {
            String ground = block instanceof NetherWartBlock ? "minecraft:soul_sand" : hasAge(state) ? "minecraft:farmland" : "minecraft:grass_block";
            Resolved g = resolve(ground, depth + 1);
            if (g != null) under = g.top();
        }
        return new Resolved(face(up, state), face(side, state), under);
    }

    private static Face face(Quad q, BlockState state) {
        return new Face(q.sprite(), state, q.tint(), null);
    }

    private boolean onBlockAtlas(TextureAtlasSprite s) {
        return s != null && atlas.equals(s.atlasLocation());
    }

    /** quads whose 4 corners share one coordinate on {@code axis} (0 x, 1 y, 2 z) */
    private static List<Quad> flat(List<Quad> quads, int axis) {
        List<Quad> out = new ArrayList<>();
        for (Quad q : quads) {
            float[] p = q.pos();
            if (p[axis] == p[3 + axis] && p[axis] == p[6 + axis] && p[axis] == p[9 + axis]) out.add(q);
        }
        return out;
    }

    /** bounding area of a quad in the plane of its face (enough to pick the biggest) */
    private static double area(Quad q) {
        double sx = span(q.pos(), 0), sy = span(q.pos(), 1), sz = span(q.pos(), 2);
        return Math.max(sx * sz, Math.max(sx * sy, sy * sz));
    }

    private static double span(float[] p, int axis) {
        float lo = p[axis], hi = lo;
        for (int i = axis; i < 12; i += 3) {
            lo = Math.min(lo, p[i]);
            hi = Math.max(hi, p[i]);
        }
        return hi - lo;
    }

    /** the state a plan means by a block: crops fully grown, logs upright, slabs/stairs at the bottom, no water in it */
    private static BlockState shownState(BlockState state) {
        BlockState s = state;
        for (Property<?> p : state.getProperties()) {
            switch (p.getName()) {
                case "age" -> {
                    if (p instanceof IntegerProperty ip) s = s.setValue(ip, Collections.max(ip.getPossibleValues()));
                }
                case "axis" -> s = with(s, p, "y");
                case "half" -> s = with(with(s, p, "bottom"), p, "lower");
                case "type" -> s = with(s, p, "bottom");
                case "waterlogged" -> s = with(s, p, "false");
                default -> { }
            }
        }
        return s;
    }

    private static <T extends Comparable<T>> BlockState with(BlockState s, Property<T> p, String value) {
        Optional<T> v = p.getValue(value);
        return v.isPresent() ? s.setValue(p, v.get()) : s;
    }

    private static boolean hasAge(BlockState s) {
        for (Property<?> p : s.getProperties()) if (p.getName().equals("age")) return true;
        return false;
    }
}
