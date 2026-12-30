package dev.lab43.mcplanner.mc.compat;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockModelPart;
import net.minecraft.client.renderer.block.model.BlockStateModel;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandler;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandlerRegistry;

import org.joml.Vector3fc;

/** The game's block models, textures and tints, as this Minecraft version keeps them. Render thread only. */
public final class Models {
    private static final Direction[] DIRS = Direction.values();

    private final Minecraft mc;
    private final BlockModelShaper set;
    private final List<BlockModelPart> parts = new ArrayList<>();
    private final Map<BakedQuad, Quad> quads = new IdentityHashMap<>();

    public Models(Minecraft mc) {
        this.mc = mc;
        this.set = mc.getModelManager().getBlockModelShaper();
    }

    /** another object after every resource reload */
    public static Object loaded(Minecraft mc) {
        return mc.getModelManager().getMissingBlockStateModel();
    }

    /** the texture all block textures are on */
    public Identifier atlas() {
        return set.getParticleIcon(Blocks.STONE.defaultBlockState()).atlasLocation();
    }

    /**
     * The faces of a block: {@code out} gets one list per direction (faces a neighbour can hide, by
     * {@code Direction.ordinal()}) and the rest at 6. False: the block has no model.
     */
    public boolean faces(BlockState state, RandomSource random, List<List<Quad>> out) {
        for (List<Quad> l : out) l.clear();
        BlockStateModel model = set.getBlockModel(state);
        if (model == null || model == mc.getModelManager().getMissingBlockStateModel()) return false;
        parts.clear();
        model.collectParts(random, parts);
        for (BlockModelPart part : parts) {
            for (Direction d : DIRS) for (BakedQuad q : part.getQuads(d)) out.get(d.ordinal()).add(quads.computeIfAbsent(q, Models::quad));
            for (BakedQuad q : part.getQuads(null)) out.get(6).add(quads.computeIfAbsent(q, Models::quad));
        }
        return true;
    }

    private static Quad quad(BakedQuad q) {
        Vector3fc a = q.position0(), b = q.position1(), c = q.position2(), d = q.position3();
        return new Quad(q.sprite(), q.isTinted() ? q.tintIndex() : -1,
                new float[] {a.x(), a.y(), a.z(), b.x(), b.y(), b.z(), c.x(), c.y(), c.z(), d.x(), d.y(), d.z()},
                new float[] {
                        UVPair.unpackU(q.packedUV0()), UVPair.unpackV(q.packedUV0()), UVPair.unpackU(q.packedUV1()), UVPair.unpackV(q.packedUV1()),
                        UVPair.unpackU(q.packedUV2()), UVPair.unpackV(q.packedUV2()), UVPair.unpackU(q.packedUV3()), UVPair.unpackV(q.packedUV3())});
    }

    /** the texture of a block's particles, or null */
    public TextureAtlasSprite particle(BlockState state) {
        BlockStateModel model = set.getBlockModel(state);
        return model == null ? null : model.particleIcon();
    }

    /** the texture of still water, lava, …, or null */
    public TextureAtlasSprite still(FluidState fluid) {
        FluidRenderHandler h = FluidRenderHandlerRegistry.INSTANCE.get(fluid.getType());
        TextureAtlasSprite[] all = h == null ? null : h.getFluidSprites(null, null, fluid);
        return all == null || all.length == 0 ? null : all[0];
    }

    /** the colour (rgb) a block's tint has at a place in the world; white when it has none */
    public int tint(BlockState state, int tint, ClientLevel level, BlockPos pos) {
        return mc.getBlockColors().getColor(state, level, pos, tint) & 0xFFFFFF; // (-1: none)
    }

    /** the colour (rgb) of a fluid at a place in the world; white when it has none */
    public int fluidTint(BlockState state, FluidState fluid, ClientLevel level, BlockPos pos) {
        FluidRenderHandler h = FluidRenderHandlerRegistry.INSTANCE.get(fluid.getType());
        return h == null ? 0xFFFFFF : h.getFluidColor(level, pos, fluid) & 0xFFFFFF;
    }

    /** a block's texture with holes or see-through parts */
    public static boolean seeThrough(BlockState state, TextureAtlasSprite sprite) {
        return ItemBlockRenderTypes.getChunkRenderType(state) != ChunkSectionLayer.SOLID;
    }

    /** block light and sky light (0…15) as vertices carry them */
    public static int light(int block, int sky) {
        return LightTexture.pack(block, sky);
    }
}
