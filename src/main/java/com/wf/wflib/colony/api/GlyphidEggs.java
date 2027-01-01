package com.wf.wflib.colony.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.wf.wflib.colony.ColonyConfig;
import com.wf.wflib.colony.ColonySpawns;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.item.StackData;
import com.wf.wflib.platform.item.Stacks;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import org.jetbrains.annotations.Nullable;

/**
 * Egg stacks. A warm egg hatches at a fixed game time, in a player's inventory, in a container the moment it is
 * opened, or on the ground; a cold one holds what it had left until warmed. Cold eggs warm up by themselves in a
 * player's inventory and on the ground, nowhere else. Times are whole minutes, so eggs of one minute stack.
 */
public final class GlyphidEggs {
    /** What a royal egg hatches into outside a farm. */
    public static final ResourceLocation ROYAL_BROOD = Ids.of(WFLib.MODID, "behemoth");
    private static final int MINUTE = 1200;
    private static final int ROYAL_COLOR = 0xFFD76E;
    private static final int PEARL = 0xFFF6E4;
    /** Of the caste's colour in the pearl. */
    private static final float TINGE = 0.5F;

    /** @param clock warm => game time of the hatch; cold => ticks left */
    private record Egg(ResourceLocation caste, boolean royal, boolean cold, long clock) {
        static final Codec<Egg> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("caste").forGetter(Egg::caste),
                Codec.BOOL.optionalFieldOf("royal", false).forGetter(Egg::royal),
                Codec.BOOL.optionalFieldOf("cold", false).forGetter(Egg::cold),
                Codec.LONG.fieldOf("clock").forGetter(Egg::clock)).apply(i, Egg::new));
    }

    private static final StackData<Egg> EGG = new StackData<>(WFLib.MODID, "glyphid_egg", Egg.CODEC);

    private GlyphidEggs() {
    }

    public static void register(IEventBus modBus) {
        EGG.register(modBus);
    }

    public static int lifeTicks() {
        return ColonyConfig.eggHatchMinutes() * MINUTE;
    }

    private static ItemStack stack(Egg egg) {
        ItemStack stack = Stacks.of(ColonyContent.GLYPHID_EGG.get());
        EGG.set(stack, egg);
        return stack;
    }

    /** Unknown caste => hatches {@link GlyphidCastes#FALLBACK}. */
    public static ItemStack cold(ResourceLocation caste, boolean royal) {
        return stack(new Egg(caste, royal, true, lifeTicks()));
    }

    /** Laid now. */
    public static ItemStack warm(ResourceLocation caste, boolean royal, long gameTime) {
        ItemStack stack = cold(caste, royal);
        warm(stack, gameTime);
        return stack;
    }

    public static boolean is(ItemStack stack) {
        return stack.getItem() == ColonyContent.GLYPHID_EGG.get();
    }

    private static Egg egg(ItemStack stack) {
        Egg egg = EGG.get(stack);
        return egg == null ? new Egg(GlyphidCastes.FALLBACK, false, true, lifeTicks()) : egg;
    }

    public static ResourceLocation caste(ItemStack stack) {
        return egg(stack).caste;
    }

    /** The only egg a captive queen can be raised from. */
    public static boolean royal(ItemStack stack) {
        return egg(stack).royal;
    }

    public static boolean isCold(ItemStack stack) {
        return egg(stack).cold;
    }

    /** Ticks to the hatch once warm; {@code <= 0} => due. */
    public static long left(ItemStack stack, long gameTime) {
        Egg egg = egg(stack);
        return egg.cold ? egg.clock : egg.clock - gameTime;
    }

    /** Stops the clock; rounded down. No-op when cold. */
    public static void chill(ItemStack stack, long gameTime) {
        Egg egg = egg(stack);
        if (!egg.cold) {
            EGG.set(stack, new Egg(egg.caste, egg.royal, true, Math.floorDiv(Math.max(0, egg.clock - gameTime), MINUTE) * (long) MINUTE));
        }
    }

    /** Starts the clock; rounded up. No-op when warm. */
    public static void warm(ItemStack stack, long gameTime) {
        Egg egg = egg(stack);
        if (egg.cold) {
            EGG.set(stack, new Egg(egg.caste, egg.royal, false, Math.ceilDiv(gameTime + egg.clock, MINUTE) * (long) MINUTE));
        }
    }

    private static int pearly(int color) {
        int mixed = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
            int pearl = PEARL >> shift & 0xFF;
            mixed |= Math.round(pearl + TINGE * ((color >> shift & 0xFF) - pearl)) << shift;
        }
        return mixed;
    }

    /** Shell tint, 0xRRGGBB. */
    public static int color(ResourceLocation caste, boolean royal) {
        if (royal) {
            return ROYAL_COLOR;
        }
        GlyphidCaste known = GlyphidCastes.loaded() ? GlyphidCastes.get(caste) : null;
        return known == null ? PEARL : pearly(known.eggColor());
    }

    /**
     * One homeless bug at {@code pos}, free space or not.
     *
     * @param victim hunted at once
     * @return null if a listener cancelled it
     */
    public static @Nullable EntityGlyphid hatch(ServerLevel level, BlockPos pos, ResourceLocation caste, @Nullable LivingEntity victim) {
        GlyphidCaste known = GlyphidCastes.get(caste);
        GlyphidCaste born = ColonySpawns.offer(level, null, ColonySpawnEvent.Source.EGG, pos,
                known == null ? GlyphidCastes.fallback() : known);
        EntityGlyphid bug = born == null ? null : Colonies.place(level, null, pos, born, false, true);
        if (bug != null && victim != null) {
            bug.setTarget(victim);
        }
        return bug;
    }
}
