package dev.lab43.mcplanner.mc.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

/** Questions about blocks that this Minecraft version answers in its own way. */
public final class Blocks {
    private Blocks() {}

    /** stands in the way: the same test vanilla's heightmaps use */
    public static boolean blocksMotion(BlockState s) {
        return s.is(BlockTags.BLOCKS_MOTION);
    }

    /** water and water, whether it flows or not */
    public static boolean sameFluid(FluidState a, FluidState b) {
        return a.getType() == b.getType();
    }

    /** the sound of placing the block, for everyone near */
    public static void playPlaced(ServerLevel level, BlockPos at, BlockState s) {
        var sound = s.getSounds(level);
        sound.placeSound().ifPresent(e -> level.playSound(null, at, e.value(), SoundSource.BLOCKS, 0.5f, sound.pitch()));
    }
}
