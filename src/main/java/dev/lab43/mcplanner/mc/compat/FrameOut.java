package dev.lab43.mcplanner.mc.compat;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.phys.Vec3;

/** Where a frame's geometry goes, right before Minecraft collects it. {@code camera}: what the poses are relative to. */
public record FrameOut(SubmitNodeCollector out, PoseStack poses, Vec3 camera) {}
