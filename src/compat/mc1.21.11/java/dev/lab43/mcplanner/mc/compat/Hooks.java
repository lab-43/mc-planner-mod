package dev.lab43.mcplanner.mc.compat;

import java.util.function.Consumer;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;

/** Where the mod hooks into this Minecraft version: a frame of the world, the HUD, other screens, keys. */
public final class Hooks {
    private Hooks() {}

    /** Every frame, when the world has been read for it. */
    public static void onExtracted(Consumer<FrameIn> then) {
        WorldRenderEvents.END_EXTRACTION.register(c -> then.accept(new FrameIn(c.world(), c.camera(), c.frustum())));
    }

    /** Every frame, right before its gizmos and geometry are collected. */
    public static void onDraw(Consumer<FrameOut> then) {
        // (before the entities, not BEFORE_DEBUG_RENDER: only then are this frame's poses there, and the gizmos are
        // collected later still)
        WorldRenderEvents.BEFORE_ENTITIES.register(c -> then.accept(new FrameOut(c.commandQueue(), c.matrices(), c.worldState().cameraRenderState.pos)));
    }

    /** Under the chat, over the rest of the HUD. */
    public static void hud(Identifier id, Consumer<Gfx> then) {
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, id, (g, delta) -> then.accept(new Gfx(g)));
    }

    /** After another screen has drawn itself. */
    public static void afterScreen(Screen screen, Consumer<Gfx> then) {
        ScreenEvents.afterRender(screen).register((s, g, mx, my, t) -> then.accept(new Gfx(g)));
    }

    public static KeyMapping key(KeyMapping key) {
        return KeyBindingHelper.registerKeyBinding(key);
    }

    /**
     * Translucent faces with a texture: entity vertices, depth test without depth write (so water, glass and our own
     * lines behind a fill still show). The banner patterns are drawn with it, and shader packs know it.
     */
    public static RenderType translucent(Identifier texture) {
        return RenderTypes.entityNoOutline(texture);
    }
}
