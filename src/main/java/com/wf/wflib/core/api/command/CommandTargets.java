package com.wf.wflib.core.api.command;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.server.level.ServerPlayer;

import java.util.Collection;
import java.util.List;

/** Target resolution; {@link #ARG} is the argument name {@link #players} reads. */
public final class CommandTargets {
    public static final String ARG = "targets";

    private CommandTargets() {
    }

    public static Collection<ServerPlayer> self(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        return List.of(ctx.getSource().getPlayerOrException());
    }

    public static Collection<ServerPlayer> players(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        return EntityArgument.getPlayers(ctx, ARG);
    }
}
