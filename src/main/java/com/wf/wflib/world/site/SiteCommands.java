package com.wf.wflib.world.site;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;
import java.util.function.ToIntFunction;
import java.util.function.ToDoubleFunction;

/**
 * {@code /wflib_resources sites list [known|unknown]}: nearest first. {@code sites set <id>|nearest
 * known|unknown|auto}.
 */
public final class SiteCommands {

    private static final int LISTED = 20;

    private SiteCommands() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("sites")
                .then(Commands.literal("list")
                        .executes(ctx -> list(ctx, null))
                        .then(Commands.literal("known").executes(ctx -> list(ctx, true)))
                        .then(Commands.literal("unknown").executes(ctx -> list(ctx, false))))
                .then(Commands.literal("set")
                        .then(choices(Commands.literal("nearest"), SiteCommands::nearest))
                        .then(choices(Commands.argument("id", IntegerArgumentType.integer(0)),
                                ctx -> IntegerArgumentType.getInteger(ctx, "id"))));
    }

    private static <T extends ArgumentBuilder<CommandSourceStack, T>> T choices(T parent,
            ToIntFunction<CommandContext<CommandSourceStack>> id) {
        return parent
                .then(Commands.literal("known").executes(ctx -> set(ctx, id.applyAsInt(ctx), true)))
                .then(Commands.literal("unknown").executes(ctx -> set(ctx, id.applyAsInt(ctx), false)))
                .then(Commands.literal("auto").executes(ctx -> set(ctx, id.applyAsInt(ctx), null)));
    }

    private static ToDoubleFunction<ResourceSite> distance(Vec3 from) {
        return s -> Math.hypot(s.x() - from.x, s.z() - from.z);
    }

    /** -1 => none; sites are overworld only. */
    private static int nearest(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        if (source.getLevel().dimension() != Level.OVERWORLD) {
            return -1;
        }
        return SiteData.get(source.getServer()).sites().stream()
                .min(Comparator.comparingDouble(distance(source.getPosition()))).map(ResourceSite::id).orElse(-1);
    }

    private static MutableComponent line(SiteData data, ResourceSite s, Vec3 from) {
        return Component.literal("#" + s.id() + " ").append(ResourceSite.name(s.target()))
                .append(String.format(" at %d %d, %.0f blocks, %d cells: %s%s", s.x(), s.z(),
                        distance(from).applyAsDouble(s), s.cells(), data.known(s) ? "known" : "unknown",
                        data.overridden(s) ? " (set)" : ""));
    }

    private static int list(CommandContext<CommandSourceStack> ctx, @Nullable Boolean known) {
        CommandSourceStack source = ctx.getSource();
        SiteData data = SiteData.get(source.getServer());
        if (!data.scanned()) {
            source.sendFailure(Component.literal("No resource sites: scan still running, or no rule carries 'known'"));
            return 0;
        }
        Vec3 from = source.getPosition();
        List<ResourceSite> match = data.sites().stream().filter(s -> known == null || data.known(s) == known)
                .sorted(Comparator.comparingDouble(distance(from))).toList();
        long knownCount = data.sites().stream().filter(data::known).count();
        MutableComponent out = Component.literal(String.format("%d site(s): %d known, %d unknown", data.sites().size(),
                knownCount, data.sites().size() - knownCount));
        match.stream().limit(LISTED).forEach(s -> out.append("\n").append(line(data, s, from)));
        if (match.size() > LISTED) {
            out.append("\n... " + (match.size() - LISTED) + " more, farther away");
        }
        source.sendSuccess(() -> out.withStyle(ChatFormatting.GRAY), false);
        return match.size();
    }

    private static int set(CommandContext<CommandSourceStack> ctx, int id, @Nullable Boolean known) {
        CommandSourceStack source = ctx.getSource();
        SiteData data = SiteData.get(source.getServer());
        ResourceSite site = data.site(id);
        if (site == null) {
            source.sendFailure(Component.literal("No such resource site"));
            return 0;
        }
        data.override(site, known);
        ResourceSites.broadcast(source.getServer());
        source.sendSuccess(() -> line(data, site, source.getPosition()), true);
        return 1;
    }
}
