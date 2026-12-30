package dev.lab43.mcplanner.mc.compat;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;

/**
 * One face of a block model: its texture, which of the block's tints colours it (-1: none), its 4 corners in block
 * coordinates (x, y, z each) and their places on the atlas (u, v each).
 */
public record Quad(TextureAtlasSprite sprite, int tint, float[] pos, float[] uv) {}
