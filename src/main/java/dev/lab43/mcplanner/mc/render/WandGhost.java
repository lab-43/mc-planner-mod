package dev.lab43.mcplanner.mc.render;

import java.util.BitSet;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;

import dev.lab43.mcplanner.core.Schematic;
import dev.lab43.mcplanner.core.SchematicInfo;
import dev.lab43.mcplanner.mc.compat.FrameOut;
import dev.lab43.mcplanner.mc.compat.Hooks;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/** The wand's ghost: a build's blocks once as a mesh at the origin, drawn wherever the player points. */
public final class WandGhost {
    private Mesh mesh;
    private Schematic made;
    private int madeTurns = -1;
    private Identifier madeAtlas;
    private final Mesh.Visible all;

    public WandGhost() {
        BitSet b = new BitSet();
        b.set(0, 1 << 14);
        all = new Mesh.Visible(b, b);
    }

    /** Draws the build with its box starting at (x, y, z). Big builds have no ghost, only the box the wand draws. */
    public void submit(FrameOut ctx, Overlay overlay, Schematic s, int turns, int x, int y, int z) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || s.count > 60_000) return;
        Identifier atlas = overlay.atlas();
        if (mesh == null || made != s || madeTurns != turns || !atlas.equals(madeAtlas)) {
            mesh = new Mesh();
            SchematicInfo ref = new SchematicInfo("", "", new int[] {s.w, s.h, s.l}, turns, false, s.count, s.format, null, List.of());
            Ghost.build(mesh, s, ref, 0, 0, 0, 0xFFFFFF, 0.65f, atlas, level, mc);
            made = s;
            madeTurns = turns;
            madeAtlas = atlas;
        }
        if (!mesh.hasFills(true)) return;
        Vec3 cam = ctx.camera();
        double cx = cam.x - x, cy = cam.y - y, cz = cam.z - z;
        Mesh m = mesh;
        PoseStack poses = ctx.poses();
        ctx.out().submitCustomGeometry(poses, Hooks.translucent(atlas), (pose, vc) -> m.emitFills(pose, vc, true, all, 1f, null, cx, cy, cz));
    }

    public void clear() {
        mesh = null;
        made = null;
    }
}
