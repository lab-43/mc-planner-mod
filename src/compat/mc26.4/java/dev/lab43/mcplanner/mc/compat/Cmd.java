package dev.lab43.mcplanner.mc.compat;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;

import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SerializableCustomSuggestion;
import net.minecraft.commands.suggestions.SuggestionContext;

import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

/** Client commands, made with this Minecraft version's argument and suggestion types. */
public final class Cmd {
    private Cmd() {}

    public static LiteralArgumentBuilder<FabricClientCommandSource> literal(String name) {
        return ClientCommands.literal(name);
    }

    public static <T> RequiredArgumentBuilder<FabricClientCommandSource, T> argument(String name, ArgumentType<T> type) {
        return ClientCommands.argument(name, type);
    }

    /** the rest of the line */
    public static ArgumentType<String> greedy() {
        return StringArgument.greedyString();
    }

    public static ArgumentType<String> word() {
        return StringArgument.word();
    }

    public static SuggestionProvider<FabricClientCommandSource> suggest(Supplier<List<String>> words) {
        return new Words(words).toBrigadier();
    }

    /** 26.4 looks at every suggestion of a command tree: one that isn't of its own kind ends the game. */
    private record Words(Supplier<List<String>> words) implements SerializableCustomSuggestion {
        @Override
        public CompletableFuture<Suggestions> generate(CommandContext<? extends SuggestionContext> c, SuggestionsBuilder b) {
            return SuggestionContext.suggest(words.get(), b);
        }

        @Override
        public SerializableCustomSuggestion.Type<Words> type() {
            return SerializableCustomSuggestion.singletonType(this); // (a client command is never sent anywhere)
        }
    }
}
