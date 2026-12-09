package com.wf.wflib.backpack.api;

import com.wf.wflib.core.api.Hook;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.capabilities.EntityCapability;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import com.wf.wflib.core.api.WFLib;

/**
 * {@link WornGear#BACKPACK} shorthands + what every {@link WornGear} shares: {@link #CONTENTS}, {@link #LOCKED}, menu
 * {@link #MENU} (another player's worn gear, refused while locked). Sync: owner full stack, trackers without contents.
 * Holders are registered by {@code BackpackSystem}.
 */
public final class Backpacks {
    public static final int MAX_SLOTS = 64;
    public static final ResourceLocation SLOTS = WornGear.BACKPACK.slots;
    /** Open + stay open within this (feet to feet); probe reach is 8. */
    public static final double VIEW_RANGE = 4;
    public static final ResourceLocation OPEN = WornGear.BACKPACK.open;

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<ItemStack>> WORN = WornGear.BACKPACK.worn;
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemContainerContents>> CONTENTS =
            DeferredHolder.create(Registries.DATA_COMPONENT_TYPE,
                    ResourceLocation.fromNamespaceAndPath(WFLib.MODID, "backpack_contents"));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> LOCKED =
            DeferredHolder.create(Registries.DATA_COMPONENT_TYPE,
                    ResourceLocation.fromNamespaceAndPath(WFLib.MODID, "backpack_locked"));
    public static final EntityCapability<IItemHandler, Void> HANDLER = WornGear.BACKPACK.handler;
    public static final DeferredHolder<MenuType<?>, MenuType<BackpackMenu>> MENU = DeferredHolder.create(
            Registries.MENU, ResourceLocation.fromNamespaceAndPath(WFLib.MODID, "backpack"));

    /** Unit mass of a stack (kg x count). */
    public static final Hook<ToDoubleFunction<ItemStack>> WEIGHER = Hook.of("backpack.weigher", s -> 0);
    /** Client: inventory panel of that gear shown => owner's slots of it active. */
    public static final Hook<Predicate<WornGear>> PANEL_SHOWN = Hook.of("backpack.panel_shown", g -> false);

    private Backpacks() {
    }

    public static ItemStack worn(Player player) {
        return WornGear.BACKPACK.worn(player);
    }

    public static BackpackContainer container(Player player) {
        return WornGear.BACKPACK.container(player);
    }

    public static boolean locked(ItemStack backpack) {
        return backpack.getOrDefault(LOCKED.get(), false);
    }

    public static NonNullList<ItemStack> contents(ItemStack backpack) {
        NonNullList<ItemStack> items = NonNullList.withSize(MAX_SLOTS, ItemStack.EMPTY);
        ItemContainerContents c = backpack.get(CONTENTS.get());
        if (c != null) {
            c.copyInto(items);
        }
        return items;
    }

    public static int used(ItemStack backpack) {
        ItemContainerContents c = backpack.get(CONTENTS.get());
        return c == null ? 0 : (int) c.nonEmptyStream().count();
    }

    /** Contents mass, before {@link BackpackSpec#contentWeight}. */
    public static double loadKg(ItemStack backpack) {
        ItemContainerContents c = backpack.get(CONTENTS.get());
        return c == null ? 0 : c.nonEmptyStream().mapToDouble(WEIGHER.get()).sum();
    }

    /** What trackers see: the stack without its contents. */
    public static ItemStack shown(ItemStack worn) {
        ItemStack s = worn.copy();
        s.remove(CONTENTS.get());
        return s;
    }
}
