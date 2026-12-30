package dev.lab43.mcplanner.mc.compat;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import org.joml.Matrix3x2fStack;

/** What the mod draws on screens and the HUD, over this Minecraft version's own graphics object. */
public final class Gfx {
    private final GuiGraphicsExtractor g;

    Gfx(GuiGraphicsExtractor g) {
        this.g = g;
    }

    public void text(Font font, String text, int x, int y, int color, boolean shadow) {
        g.text(font, text, x, y, color, shadow);
    }

    public void text(Font font, FormattedCharSequence text, int x, int y, int color, boolean shadow) {
        g.text(font, text, x, y, color, shadow);
    }

    public void centeredText(Font font, Component text, int x, int y, int color) {
        g.centeredText(font, text, x, y, color);
    }

    public void centeredText(Font font, FormattedCharSequence text, int x, int y, int color) {
        g.centeredText(font, text, x, y, color);
    }

    public void fill(int x0, int y0, int x1, int y1, int color) {
        g.fill(x0, y0, x1, y1, color);
    }

    public void enableScissor(int x0, int y0, int x1, int y1) {
        g.enableScissor(x0, y0, x1, y1);
    }

    public void disableScissor() {
        g.disableScissor();
    }

    public int guiWidth() {
        return g.guiWidth();
    }

    public int guiHeight() {
        return g.guiHeight();
    }

    public Matrix3x2fStack pose() {
        return g.pose();
    }
}
