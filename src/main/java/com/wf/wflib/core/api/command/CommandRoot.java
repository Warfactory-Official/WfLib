package com.wf.wflib.core.api.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import com.wf.wflib.core.api.OrderedRegistry;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Named Brigadier root; contributors apply in {@link OrderedRegistry} order, frozen at startup. */
public final class CommandRoot {
    private final String name;
    private final String[] aliases;
    private final Predicate<CommandSourceStack> gate;
    private final String prefix;
    private final OrderedRegistry<Consumer<LiteralArgumentBuilder<CommandSourceStack>>> contributors;

    private CommandRoot(String name, Predicate<CommandSourceStack> gate, String[] aliases) {
        this.name = name;
        this.gate = gate;
        this.aliases = aliases;
        this.prefix = "[" + name + "] ";
        this.contributors = OrderedRegistry.create(name + ":subcommand");
    }

    /** Root and every alias require {@code gate}. */
    public static CommandRoot create(String name, Predicate<CommandSourceStack> gate, String... aliases) {
        return new CommandRoot(name, gate, aliases);
    }

    /** Contributor mutates the root builder itself. */
    public void contribute(ResourceLocation id, int priority, Consumer<LiteralArgumentBuilder<CommandSourceStack>> c) {
        contributors.register(id, priority, c);
    }

    /** Contributor yields one subcommand literal. */
    public void sub(ResourceLocation id, int priority, Supplier<LiteralArgumentBuilder<CommandSourceStack>> s) {
        contributors.register(id, priority, root -> root.then(s.get()));
    }

    public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal(name).requires(gate);
        contributors.values().forEach(c -> c.accept(root));
        LiteralCommandNode<CommandSourceStack> node = dispatcher.register(root);
        for (String alias : aliases) {
            dispatcher.register(Commands.literal(alias).requires(gate).redirect(node));
        }
    }

    /** @return 1 */
    public int success(CommandSourceStack src, String message) {
        src.sendSuccess(() -> Component.literal(prefix + message), false);
        return 1;
    }

    /** @return 0 */
    public int failure(CommandSourceStack src, String message) {
        src.sendFailure(Component.literal(prefix + message));
        return 0;
    }
}
