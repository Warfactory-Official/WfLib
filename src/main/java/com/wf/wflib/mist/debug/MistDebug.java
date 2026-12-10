package com.wf.wflib.mist.debug;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.wf.wflib.mist.api.GasCloud;
import com.wf.wflib.mist.api.MistEffects;
import com.wf.wflib.mist.api.WFFluids;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** {@code /wflib gas [radius] [agent fluid]}; agent default mustard. */
public final class MistDebug {
    private static final DynamicCommandExceptionType NOT_AGENT =
            new DynamicCommandExceptionType(id -> Component.literal(id + " is not a mist agent"));

    private MistDebug() {
    }

    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("wflib")
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("gas")
                        .executes(ctx -> spawnGas(ctx.getSource(), GasCloud.DEFAULT_RADIUS, WFFluids.MUSTARD_GAS.get()))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(1, 32))
                                .executes(ctx -> spawnGas(ctx.getSource(),
                                        IntegerArgumentType.getInteger(ctx, "radius"), WFFluids.MUSTARD_GAS.get()))
                                .then(Commands.argument("agent", ResourceLocationArgument.id())
                                        .executes(ctx -> spawnGas(ctx.getSource(),
                                                IntegerArgumentType.getInteger(ctx, "radius"),
                                                agent(ResourceLocationArgument.getId(ctx, "agent"))))))));
    }

    private static Fluid agent(ResourceLocation id) throws CommandSyntaxException {
        Fluid f = BuiltInRegistries.FLUID.getOptional(id).orElse(null);
        if (f == null || MistEffects.get(f) == null) {
            throw NOT_AGENT.create(id);
        }
        return f;
    }

    /** The {@link GasCloud#spawn} call a chemical warhead makes, without flying a missile at something. */
    private static int spawnGas(CommandSourceStack src, int radius, Fluid agent) {
        Vec3 pos = src.getPosition();
        int cells = GasCloud.spawn(src.getLevel(), agent, pos, radius, GasCloud.DEFAULT_MAX_CELLS,
                GasCloud.DEFAULT_DURATION);
        src.sendSuccess(() -> Component.literal("Released " + BuiltInRegistries.FLUID.getKey(agent) + " at "
                + BlockPos.containing(pos) + ": " + cells + " cells"), true);
        return cells;
    }
}
