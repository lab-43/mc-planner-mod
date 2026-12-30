package dev.lab43.mcplanner.mc;

import com.mojang.blaze3d.platform.InputConstants;

import dev.lab43.mcplanner.core.PlanObject;
import dev.lab43.mcplanner.core.Status;
import dev.lab43.mcplanner.mc.compat.FrameOut;
import dev.lab43.mcplanner.mc.compat.Hooks;
import dev.lab43.mcplanner.mc.compat.Sys;
import dev.lab43.mcplanner.mc.compat.Ui;
import dev.lab43.mcplanner.mc.gui.ChestPanel;
import dev.lab43.mcplanner.mc.gui.MarkerScreen;
import dev.lab43.mcplanner.mc.gui.PlannerScreen;
import dev.lab43.mcplanner.mc.render.Overlay;

import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.ChestBlock;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.loader.api.FabricLoader;

/**
 * MC Planner for Minecraft (Fabric, client only): shows plans from app.mc-planner.com — or a .mcplan file — as an
 * overlay in the world. Works on any server, the server needs nothing.
 *
 * <p>J opens the menu, N switches the overlay, /mcplanner has the rest.
 */
public final class McPlannerClient implements ClientModInitializer {
    public static final String MOD_ID = "mcplanner";
    public static final SystemToast.SystemToastId TOAST = new SystemToast.SystemToastId(6000L);

    private static KeyMapping keyMenu, keyOverlay, keyMarker, keyNearest;
    private static Planner planner;
    private static Overlay overlay;
    private static Hud hud;
    private static Screen pending;
    private static String arrivedAt;

    @Override
    public void onInitializeClient() {
        KeyMapping.Category cat = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
        keyMenu = Hooks.key(new KeyMapping("key.mcplanner.menu", Sys.KEYBOARD, InputConstants.KEY_J, cat));
        keyOverlay = Hooks.key(new KeyMapping("key.mcplanner.overlay", Sys.KEYBOARD, InputConstants.KEY_N, cat));
        keyMarker = Hooks.key(new KeyMapping("key.mcplanner.marker", Sys.KEYBOARD, InputConstants.UNKNOWN.getValue(), cat));
        keyNearest = Hooks.key(new KeyMapping("key.mcplanner.nearest", Sys.KEYBOARD, InputConstants.UNKNOWN.getValue(), cat));

        ClientLifecycleEvents.CLIENT_STARTED.register(mc -> {
            planner = Planner.init(mc);
            overlay = new Overlay(planner);
            hud = new Hud(planner, overlay);
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
            if (planner != null) planner.shutdown();
        });
        ClientTickEvents.END_CLIENT_TICK.register(McPlannerClient::tick);
        // a chest's or a barrel's screen near a planned building: what it needs, and building from it (gui/ChestPanel)
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> ChestPanel.attach(planner, mc, screen, w, h));
        ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> mc.execute(() -> {
            if (planner != null) planner.onJoin();
        }));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> mc.execute(() -> {
            if (planner != null) {
                planner.onLeave();
                planner.wand.forget();
                planner.chests.forget();
            }
        }));
        Hooks.onExtracted(ctx -> {
            if (overlay != null) overlay.extract(ctx);
        });
        Hooks.onDraw(ctx -> {
            if (overlay != null) overlay.submit(ctx);
            if (planner != null && overlay != null) drawBuilding(ctx);
        });
        // worlds the player hosts: building chests and the wand place blocks on the integrated server's own thread
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (planner == null) return;
            try {
                planner.chests.serverTick(server);
                planner.wand.serverTick(server);
            } catch (RuntimeException e) {
                buildError("building", e);
            }
        });
        ClientPreAttackCallback.EVENT.register((mc, player, clicks) -> planner != null && planner.wand.held() && (clicks == 0 || planner.wand.attack()));
        UseItemCallback.EVENT.register((player, level, hand) -> wandUse(level, hand));
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> wandUse(level, hand));
        Hooks.hud(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), g -> {
            if (hud != null) hud.extract(g);
        });
        ClientCommandRegistrationCallback.EVENT.register(Commands::register);
    }

    private static void tick(Minecraft mc) {
        if (planner == null) return;
        if (pending != null && Ui.screen(mc) == null) {
            Screen s = pending;
            pending = null;
            Ui.open(mc, s);
        }
        while (keyMenu.consumeClick()) {
            if (Ui.screen(mc) == null) Ui.open(mc, new PlannerScreen(null));
        }
        while (keyOverlay.consumeClick()) toggleOverlay();
        while (keyMarker.consumeClick()) {
            String why = planner.whyReadOnly();
            if (why != null) actionBar(why, ChatFormatting.RED);
            else if (Ui.screen(mc) == null) Ui.open(mc, new MarkerScreen(null));
        }
        while (keyNearest.consumeClick()) navigateNearest(mc);
        planner.tick();
        planner.chests.tick();
        overlay.tick();
        hud.tick();
        chestHint(mc);
        checkArrival(mc);
    }

    /** the buildings whose chest hint was shown this session */
    private static final java.util.Set<String> hinted = new java.util.HashSet<>();

    /** Holding a chest or a barrel inside a planned building: once, how it can build it. */
    private static void chestHint(Minecraft mc) {
        if (mc.player == null || Ui.screen(mc) != null) return;
        PlanObject in = hud.inside();
        if (in == null || in.schematic == null || hinted.contains(in.id)) return;
        if (!(mc.player.getMainHandItem().getItem() instanceof BlockItem bi)) return;
        if (!(bi.getBlock() instanceof ChestBlock) && !(bi.getBlock() instanceof BarrelBlock)) return;
        hinted.add(in.id);
        actionBar("Place it and open it: it can build " + Texts.ellipsize(in.name, 30) + " for you", ChatFormatting.YELLOW);
    }

    private static boolean warnedBuild;

    private static void buildError(String where, RuntimeException e) {
        if (!warnedBuild) {
            Planner.LOG.warn("MC Planner: {} failed", where, e);
            Planner.noteError(where, e);
        }
        warnedBuild = true;
    }

    private static void drawBuilding(FrameOut ctx) {
        try {
            planner.chests.draw();
            planner.wand.draw(ctx, overlay);
        } catch (RuntimeException e) {
            buildError("building: drawing", e);
        }
    }

    /** the wand takes right clicks on the client; nothing of them goes to the server */
    private static InteractionResult wandUse(Level level, InteractionHand hand) {
        if (planner == null || !level.isClientSide() || !planner.wand.held()) return InteractionResult.PASS;
        // (what's in the other hand isn't used either)
        if (hand == InteractionHand.MAIN_HAND) planner.wand.use();
        return InteractionResult.FAIL;
    }

    /** open a screen on the next tick (commands run while the chat screen is still closing) */
    static void openLater(Screen s) {
        pending = s;
    }

    static Hud hud() {
        return hud;
    }

    static void toggleOverlay() {
        planner.config.overlay = !planner.config.overlay;
        planner.saveConfig();
        actionBar("MC Planner overlay " + (planner.config.overlay ? "on" : "off"), ChatFormatting.GRAY);
    }

    private static void actionBar(String text, ChatFormatting style) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) Ui.actionBar(mc.player, Component.literal(text).withStyle(style));
    }

    /** the nearest object that isn't done (and isn't the current target) */
    private static void navigateNearest(Minecraft mc) {
        if (mc.player == null) return;
        PlanObject best = null;
        double bestD = Double.MAX_VALUE;
        PlanObject current = planner.navTarget();
        for (PlanObject o : planner.here()) {
            if (o.status == Status.DONE || !planner.config.isVisible(o) || o.bounds() == null) continue;
            if (current != null && current.id.equals(o.id)) continue;
            var b = o.bounds();
            double d = Math.hypot((b.x0() + b.x1() + 1) / 2.0 - mc.player.getX(), (b.z0() + b.z1() + 1) / 2.0 - mc.player.getZ());
            if (d < bestD) {
                bestD = d;
                best = o;
            }
        }
        if (best == null) {
            actionBar("Nothing left to build nearby", ChatFormatting.GRAY);
            return;
        }
        planner.navigate(best);
        actionBar("Navigating to " + best.name + " · " + Texts.distance(bestD), ChatFormatting.YELLOW);
    }

    /** reaching the navigation target ends navigation */
    private static void checkArrival(Minecraft mc) {
        PlanObject t = planner.navTarget();
        if (t == null || mc.player == null || !t.dimension.equals(planner.dimension())) return;
        PlanObject in = hud.inside();
        var b = t.bounds();
        boolean there = in != null && in.id.equals(t.id);
        if (!there && b != null) {
            there = b.distanceTo(mc.player.getX(), mc.player.getZ()) < 2.5;
        }
        if (there && !t.id.equals(arrivedAt)) {
            arrivedAt = t.id;
            planner.navigate(null);
            planner.toast("Arrived", t.name + " · " + t.status.label());
        } else if (!there) {
            arrivedAt = null;
        }
    }

    public static String version() {
        return FabricLoader.getInstance().getModContainer(MOD_ID)
                .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("dev");
    }
}
