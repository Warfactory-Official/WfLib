package com.wf.wflib.knockdown.debug;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.wf.ahf.rig.HumanoidRig;
import com.wf.wflib.damage.api.BodyImpulses;
import com.wf.wflib.knockdown.KnockdownServer;
import com.wf.wflib.platform.world.Actors;
import com.wf.wflib.round.api.KineticPreset;
import com.wf.wflib.round.api.KineticPresets;
import com.wf.wflib.round.api.Rounds;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Arrays;
import java.util.Collection;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * {@code /wflib knock <players> hit <part> <N s> [from]}, {@code shot <part> <preset> [from]}, {@code blast <push> [from]},
 * {@code ram <m/s> [from]}. {@code from}: degrees clockwise from the victim's front the threat stands at. Hit skips
 * flight, armour and damage; shot is a live round from {@link #RANGE}.
 */
public final class KnockdownCommands {

    private static final double RANGE = 5.0;
    /** Bumper height, m. */
    private static final double BUMPER = 0.8;

    private interface Threat {
        /** @param way unit, horizontal, away from the threat */
        void strike(ServerPlayer victim, Vec3 way);
    }

    private interface Reader {
        Threat read(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException;
    }

    private KnockdownCommands() {
    }

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("wflib").then(Commands.literal("knock")
                .requires(Actors::gameMaster)
                .then(Commands.argument("players", EntityArgument.players())
                        .then(Commands.literal("hit").then(part().then(from(
                                Commands.argument("impulse", DoubleArgumentType.doubleArg(0, 1000)), ctx -> {
                                    HumanoidRig.LocalRig.Slot slot = slot(ctx);
                                    double impulse = DoubleArgumentType.getDouble(ctx, "impulse");
                                    return (p, way) -> BodyImpulses.hit(p, centre(p, slot), way.scale(impulse));
                                }))))
                        .then(Commands.literal("shot").then(part().then(from(
                                Commands.argument("preset", ResourceLocationArgument.id())
                                        .suggests((ctx, b) -> SharedSuggestionProvider.suggestResource(KineticPresets.ids(), b)),
                                ctx -> {
                                    HumanoidRig.LocalRig.Slot slot = slot(ctx);
                                    KineticPreset preset = KineticPresets.get(ResourceLocationArgument.getId(ctx, "preset"));
                                    return preset == null ? null : (p, way) -> Rounds.launch((ServerLevel) p.level(), preset,
                                            centre(p, slot).subtract(way.scale(RANGE)), way.scale(preset.muzzleSpeed()), null, null);
                                }))))
                        .then(Commands.literal("blast").then(from(
                                Commands.argument("push", DoubleArgumentType.doubleArg(0, 5)), ctx -> {
                                    double push = DoubleArgumentType.getDouble(ctx, "push");
                                    return (p, way) -> BodyImpulses.blast(p, way.scale(push));
                                })))
                        .then(Commands.literal("ram").then(from(
                                Commands.argument("speed", DoubleArgumentType.doubleArg(0, 50)), ctx -> {
                                    double speed = DoubleArgumentType.getDouble(ctx, "speed");
                                    return (p, way) -> BodyImpulses.ram(p, p.position().add(0, BUMPER, 0), way.scale(speed));
                                }))))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> part() {
        return Commands.argument("part", StringArgumentType.word()).suggests((ctx, b) -> SharedSuggestionProvider.suggest(
                Stream.of(HumanoidRig.LocalRig.SLOTS).map(s -> s.name().toLowerCase(Locale.ROOT)), b));
    }

    private static <T extends ArgumentBuilder<CommandSourceStack, T>> T from(T last, Reader reader) {
        return last.executes(ctx -> run(ctx, reader, 0))
                .then(Commands.argument("from", DoubleArgumentType.doubleArg(-360, 360))
                        .executes(ctx -> run(ctx, reader, DoubleArgumentType.getDouble(ctx, "from"))));
    }

    private static HumanoidRig.LocalRig.Slot slot(CommandContext<CommandSourceStack> ctx) {
        String name = StringArgumentType.getString(ctx, "part");
        return Arrays.stream(HumanoidRig.LocalRig.SLOTS).filter(s -> s.name().equalsIgnoreCase(name)).findFirst()
                .orElse(HumanoidRig.LocalRig.Slot.CHEST);
    }

    private static Vec3 centre(ServerPlayer p, HumanoidRig.LocalRig.Slot slot) {
        Vec3 c = slot.get(HumanoidRig.compute(p)).center();
        double yaw = Math.toRadians(p.yBodyRot), fx = -Math.sin(yaw), fz = Math.cos(yaw);
        return p.position().add(-c.x * fz + c.z * fx, c.y, c.x * fx + c.z * fz);
    }

    private static int run(CommandContext<CommandSourceStack> ctx, Reader reader, double from) throws CommandSyntaxException {
        CommandSourceStack src = ctx.getSource();
        Threat threat = reader.read(ctx);
        if (threat == null) {
            src.sendFailure(Component.literal("No such round"));
            return 0;
        }
        Collection<ServerPlayer> players = EntityArgument.getPlayers(ctx, "players");
        int struck = 0;
        for (ServerPlayer p : players) {
            String name = p.getScoreboardName();
            if (KnockdownServer.exempt(p)) {
                src.sendFailure(Component.literal(name + " cannot be knocked down (creative, spectator, riding or dead)"));
                continue;
            }
            KnockdownServer.watch(p, (ratio, load) -> src.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                    "%s: topple %.2f, judged at %.2f => %s", name, ratio, load, KnockdownServer.verdict(load))), false));
            threat.strike(p, Vec3.directionFromRotation(0, (float) (p.yBodyRot + from)).scale(-1));
            struck++;
        }
        return struck;
    }
}
