package dev.lab43.mcplanner.mc.compat;

import java.util.function.Consumer;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;

/** Where the mod hooks into this Minecraft version: a frame of the world, the HUD, other screens, keys. */
public final class Hooks {
    private Hooks() {}

    /** Every frame, when the world has been read for it. */
    public static void onExtracted(Consumer<FrameIn> then) {
        LevelExtractionEvents.END_EXTRACTION.register(c -> then.accept(new FrameIn(c.level(), c.camera(), c.camera().getCullFrustum())));
    }

    /** Every frame, right before its gizmos and geometry are collected. */
    public static void onDraw(Consumer<FrameOut> then) {
        LevelRenderEvents.BEFORE_GIZMOS.register(c -> then.accept(new FrameOut(c.submitNodeCollector(), c.poseStack(), c.levelState().cameraRenderState.pos)));
    }

    /** Under the chat, over the rest of the HUD. */
    public static void hud(Identifier id, Consumer<Gfx> then) {
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, id, (g, delta) -> then.accept(new Gfx(g)));
    }

    /** After another screen has drawn itself. */
    public static void afterScreen(Screen screen, Consumer<Gfx> then) {
        ScreenEvents.afterExtract(screen).register((s, g, mx, my, t) -> then.accept(new Gfx(g)));
    }

    public static KeyMapping key(KeyMapping key) {
        return KeyMappingHelper.registerKeyMapping(key);
    }

    /**
     * Translucent faces with a texture: entity vertices, depth test without depth write (so water, glass and our own
     * lines behind a fill still show). The banner patterns' type: shader packs know how to draw it.
     */
    public static RenderType translucent(Identifier texture) {
        return RenderTypes.bannerPattern(texture);
    }
}
