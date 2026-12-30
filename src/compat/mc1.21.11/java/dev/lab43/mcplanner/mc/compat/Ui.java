package dev.lab43.mcplanner.mc.compat;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

import net.fabricmc.fabric.api.client.screen.v1.Screens;

/** The open screen, toasts, the action bar: where this Minecraft version keeps them. */
public final class Ui {
    private Ui() {}

    public static Screen screen(Minecraft mc) {
        return mc.screen;
    }

    public static void open(Minecraft mc, Screen screen) {
        mc.setScreen(screen);
    }

    public static ToastManager toasts(Minecraft mc) {
        return mc.getToastManager();
    }

    /** F1 */
    public static boolean hudHidden(Minecraft mc) {
        return mc.options.hideGui;
    }

    /** F3 */
    public static boolean debugShown(Minecraft mc) {
        return mc.gui.getDebugOverlay().showDebugScreen();
    }

    /** a line above the hotbar */
    public static void actionBar(LocalPlayer player, Component text) {
        player.displayClientMessage(text, true);
    }

    /** the live list of a screen's widgets */
    public static List<AbstractWidget> widgets(Screen screen) {
        return Screens.getButtons(screen);
    }
}
