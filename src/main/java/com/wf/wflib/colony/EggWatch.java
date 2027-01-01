package com.wf.wflib.colony;

import com.wf.wflib.colony.api.ColonyContent;
import com.wf.wflib.colony.api.GlyphidEggs;
import com.wf.wflib.platform.world.Actors;
import com.wf.wflib.platform.world.Levels;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Clocks of the eggs players carry or look at. Worn packs are slots of the inventory menu.
 * Gap: eggs in a container nobody opens stay eggs.
 */
public final class EggWatch {
    static final int INTERVAL = 20;
    /** Ticks left at which the carrier is told. */
    static final int[] WARN = {6000, 1200, 200};

    private EggWatch() {
    }

    static void tick(ServerLevel level) {
        if (Levels.time(level) % INTERVAL != 0) {
            return;
        }
        for (ServerPlayer player : List.copyOf(level.players())) {
            check(level, player);
        }
    }

    /** One second's worth for one player. */
    public static void check(ServerLevel level, ServerPlayer player) {
        if (player.isDeadOrDying()) {
            return;
        }
        long now = Levels.time(level);
        long nearest = Long.MAX_VALUE;
        for (Slot slot : player.inventoryMenu.slots) {
            if (GlyphidEggs.is(slot.getItem())) {
                nearest = Math.min(nearest, carried(level, player, slot, now));
            }
        }
        if (player.containerMenu != player.inventoryMenu) {
            for (Slot slot : player.containerMenu.slots) {
                if (slot.container != player.getInventory() && GlyphidEggs.is(slot.getItem())
                        && !GlyphidEggs.isCold(slot.getItem()) && GlyphidEggs.left(slot.getItem(), now) <= 0
                        && slot.mayPickup(player)) {
                    hatch(level, player, slot);
                }
            }
        }
        for (int warn : WARN) {
            if (nearest <= warn && nearest > warn - INTERVAL) {
                Actors.hint(player, (warn < 1200 ? Component.translatable("item.wflib.glyphid_egg.warn.now")
                        : Component.translatable("item.wflib.glyphid_egg.warn", GlyphidEggItem.minutes(warn)))
                        .withStyle(ChatFormatting.RED));
                Levels.sound(level, player.position(), ColonyContent.GLYPHID_PLATE.get(), SoundSource.HOSTILE, 0.6F, 1.7F);
            }
        }
    }

    /** @return ticks this slot's eggs have left */
    private static long carried(ServerLevel level, ServerPlayer player, Slot slot, long now) {
        ItemStack stack = slot.getItem();
        if (GlyphidEggs.isCold(stack)) {
            ItemStack warmed = stack.copy();
            GlyphidEggs.warm(warmed, now);
            slot.set(warmed);
            return GlyphidEggs.left(warmed, now);
        }
        long left = GlyphidEggs.left(stack, now);
        if (left <= 0) {
            hatch(level, player, slot);
            return Long.MAX_VALUE;
        }
        return left;
    }

    private static void hatch(ServerLevel level, ServerPlayer player, Slot slot) {
        if (level.getDifficulty() == Difficulty.PEACEFUL) {
            return;
        }
        ItemStack taken = slot.remove(slot.getItem().getCount());
        slot.setChanged();
        if (GlyphidEggs.is(taken)) {
            hatch(level, player.blockPosition(), taken, Actors.mortal(player) ? player : null);
        }
    }

    private static void hatch(ServerLevel level, BlockPos pos, ItemStack eggs, @Nullable LivingEntity victim) {
        for (int i = 0; i < eggs.getCount(); i++) {
            GlyphidEggs.hatch(level, pos, GlyphidEggs.caste(eggs), victim);
        }
        Levels.sound(level, pos.getCenter(), ColonyContent.GLYPHID_SPLAT.get(), SoundSource.HOSTILE, 1.0F, 0.8F);
    }

    static void onGround(ServerLevel level, ItemEntity entity) {
        long now = Levels.time(level);
        ItemStack stack = entity.getItem();
        if (GlyphidEggs.isCold(stack)) {
            ItemStack warmed = stack.copy();
            GlyphidEggs.warm(warmed, now);
            entity.setItem(warmed);
        } else if (GlyphidEggs.left(stack, now) <= 0 && level.getDifficulty() != Difficulty.PEACEFUL) {
            entity.discard();
            hatch(level, entity.blockPosition(), stack, null);
        }
    }
}
