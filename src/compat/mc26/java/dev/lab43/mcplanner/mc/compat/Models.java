package dev.lab43.mcplanner.mc.compat;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

import org.joml.Vector3fc;

/** The game's block models, textures and tints, as this Minecraft version keeps them. Render thread only. */
public final class Models {
    private static final Direction[] DIRS = Direction.values();

    private final Minecraft mc;
    private final BlockStateModelSet set;
    private final List<BlockStateModelPart> parts = new ArrayList<>();
    private final Map<BakedQuad, Quad> quads = new IdentityHashMap<>();

    public Models(Minecraft mc) {
        this.mc = mc;
        this.set = mc.getModelManager().getBlockStateModelSet();
    }

    /** another object after every resource reload */
    public static Object loaded(Minecraft mc) {
        return mc.getModelManager().getBlockStateModelSet();
    }

    /** the texture all block textures are on */
    public Identifier atlas() {
        return set.getParticleMaterial(Blocks.STONE.defaultBlockState()).sprite().atlasLocation();
    }

    /**
     * The faces of a block: {@code out} gets one list per direction (faces a neighbour can hide, by
     * {@code Direction.ordinal()}) and the rest at 6. False: the block has no model.
     */
    public boolean faces(BlockState state, RandomSource random, List<List<Quad>> out) {
        for (List<Quad> l : out) l.clear();
        BlockStateModel model = set.get(state);
        if (model == null || model == set.missingModel()) return false;
        parts.clear();
        model.collectParts(random, parts);
        for (BlockStateModelPart part : parts) {
            for (Direction d : DIRS) for (BakedQuad q : part.getQuads(d)) out.get(d.ordinal()).add(quads.computeIfAbsent(q, Models::quad));
            for (BakedQuad q : part.getQuads(null)) out.get(6).add(quads.computeIfAbsent(q, Models::quad));
        }
        return true;
    }

    private static Quad quad(BakedQuad q) {
        var info = q.materialInfo();
        Vector3fc a = q.position0(), b = q.position1(), c = q.position2(), d = q.position3();
        return new Quad(info.sprite(), info.isTinted() ? info.tintIndex() : -1,
                new float[] {a.x(), a.y(), a.z(), b.x(), b.y(), b.z(), c.x(), c.y(), c.z(), d.x(), d.y(), d.z()},
                new float[] {
                        UVPair.unpackU(q.packedUV0()), UVPair.unpackV(q.packedUV0()), UVPair.unpackU(q.packedUV1()), UVPair.unpackV(q.packedUV1()),
                        UVPair.unpackU(q.packedUV2()), UVPair.unpackV(q.packedUV2()), UVPair.unpackU(q.packedUV3()), UVPair.unpackV(q.packedUV3())});
    }

    /** the texture of a block's particles, or null */
    public TextureAtlasSprite particle(BlockState state) {
        BlockStateModel model = set.get(state);
        return model == null || model.particleMaterial() == null ? null : model.particleMaterial().sprite();
    }

    /** the texture of still water, lava, …, or null */
    public TextureAtlasSprite still(FluidState fluid) {
        FluidModel fm = mc.getModelManager().getFluidStateModelSet().get(fluid);
        return fm == null || fm.stillMaterial() == null ? null : fm.stillMaterial().sprite();
    }

    /** the colour (rgb) a block's tint has at a place in the world; white when it has none */
    public int tint(BlockState state, int tint, ClientLevel level, BlockPos pos) {
        BlockTintSource src = mc.getBlockColors().getTintSource(state, tint);
        return src == null ? 0xFFFFFF : src.colorInWorld(state, level, pos) & 0xFFFFFF;
    }

    /** the colour (rgb) of a fluid at a place in the world; white when it has none */
    public int fluidTint(BlockState state, FluidState fluid, ClientLevel level, BlockPos pos) {
        FluidModel fm = mc.getModelManager().getFluidStateModelSet().get(fluid);
        return fm == null || fm.tintSource() == null ? 0xFFFFFF : fm.tintSource().colorInWorld(state, level, pos) & 0xFFFFFF;
    }

    /** a block's texture with holes or see-through parts */
    public static boolean seeThrough(BlockState state, TextureAtlasSprite sprite) {
        return !sprite.transparency().isOpaque();
    }

    /** block light and sky light (0…15) as vertices carry them */
    public static int light(int block, int sky) {
        return LightCoordsUtil.pack(block, sky);
    }
}
