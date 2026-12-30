package dev.lab43.mcplanner.mc.compat;

import java.util.List;
import java.util.function.Supplier;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;

import net.minecraft.commands.SharedSuggestionProvider;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

/** Client commands, made with this Minecraft version's argument and suggestion types. */
public final class Cmd {
    private Cmd() {}

    public static LiteralArgumentBuilder<FabricClientCommandSource> literal(String name) {
        return ClientCommandManager.literal(name);
    }

    public static <T> RequiredArgumentBuilder<FabricClientCommandSource, T> argument(String name, ArgumentType<T> type) {
        return ClientCommandManager.argument(name, type);
    }

    /** the rest of the line */
    public static ArgumentType<String> greedy() {
        return StringArgumentType.greedyString();
    }

    public static ArgumentType<String> word() {
        return StringArgumentType.word();
    }

    public static SuggestionProvider<FabricClientCommandSource> suggest(Supplier<List<String>> words) {
        return (c, b) -> SharedSuggestionProvider.suggest(words.get(), b);
    }
}
