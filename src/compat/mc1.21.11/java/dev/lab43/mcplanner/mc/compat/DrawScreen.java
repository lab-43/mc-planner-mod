package dev.lab43.mcplanner.mc.compat;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** A screen whose own drawing doesn't name this Minecraft version's classes: {@link #draw} comes after the widgets. */
public abstract class DrawScreen extends Screen {
    protected DrawScreen(Component title) {
        super(title);
    }

    @Override
    public final void render(GuiGraphics g, int mouseX, int mouseY, float a) {
        super.render(g, mouseX, mouseY, a);
        draw(new Gfx(g), mouseX, mouseY);
    }

    protected void draw(Gfx g, int mouseX, int mouseY) {}
}
