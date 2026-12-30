package dev.lab43.mcplanner.mc.compat;

import java.net.URI;
import java.nio.file.Path;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.Util;

/** Folders, links and keys: what this Minecraft version hands to the computer. */
public final class Sys {
    /** the kind of key a keyboard key is */
    public static final InputConstants.Type KEYBOARD = InputConstants.Type.KEYSYM;

    private Sys() {}

    public static void openPath(Path path) {
        Util.getPlatform().openPath(path);
    }

    public static void openUri(String uri) {
        Util.getPlatform().openUri(URI.create(uri));
    }

    /** "Do you want to open this link?", then the browser */
    public static void confirmLink(Screen from, String uri, boolean trusted) {
        URI to;
        try {
            to = URI.create(uri);
        } catch (IllegalArgumentException e) {
            return; // not an address (a plan's link is what someone typed)
        }
        ConfirmLinkScreen.confirmLinkNow(from, to, trusted);
    }
}
