package dev.lab43.mcplanner.mc.compat;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;

/** What a frame is looking at, when Minecraft has read the world for it. */
public record FrameIn(ClientLevel level, Camera camera, Frustum frustum) {}
