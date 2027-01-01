package com.wf.wflib.spacesuit.api;

import com.wf.wflib.backpack.api.WornGear;
import com.wf.wflib.core.api.OrderedRegistry;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredHolder;
import org.jetbrains.annotations.Nullable;

/** Space suits: chest pieces some {@link #SOURCES} entry knows. Inert without a {@link SpaceEnvironment} or a source. */
public final class SpaceSuits {
    /** Which stacks are suits. */
    @FunctionalInterface
    public interface Source {
        @Nullable
        SpaceSuit of(ItemStack stack);
    }

    public static final OrderedRegistry<Source> SOURCES = OrderedRegistry.create("spacesuit", "space suits");

    public static final ResourceKey<DamageType> NO_AIR = ResourceKey.create(Registries.DAMAGE_TYPE, Ids.of(WFLib.MODID, "no_air"));

    /** Seconds of the suit's own air used; absent = full. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> AIR_USED =
            DeferredHolder.create(Registries.DATA_COMPONENT_TYPE, Ids.of(WFLib.MODID, "suit_air_used"));

    @Nullable
    private static volatile SpaceEnvironment environment;

    private SpaceSuits() {
    }

    public static void install(SpaceEnvironment env) {
        environment = env;
    }

    /** Null: no space mod, or no suit exists => nobody needs air, nobody's flight is limited. */
    @Nullable
    public static SpaceEnvironment environment() {
        return SOURCES.values().isEmpty() ? null : environment;
    }

    @Nullable
    public static SpaceSuit of(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        for (Source source : SOURCES.values()) {
            SpaceSuit suit = source.of(stack);
            if (suit != null) {
                return suit;
            }
        }
        return null;
    }

    public static ItemStack worn(Player player) {
        return player.getItemBySlot(EquipmentSlot.CHEST);
    }

    /** Without the pack's. */
    public static int airLeft(ItemStack stack, SpaceSuit suit) {
        return Math.max(0, suit.air() - stack.getOrDefault(AIR_USED.get(), 0));
    }

    /** May fly: suit + {@link SuitPack} with both fluids, or creative mode. */
    public static boolean flies(Player player) {
        return player.hasInfiniteMaterials() || flies(of(worn(player)), SuitFeed.of(player));
    }

    public static boolean flies(@Nullable SpaceSuit suit, @Nullable SuitFeed pack) {
        return suit != null && pack != null && pack.thrustSeconds() > 0;
    }

    /** Of the worn pack; null without, and in creative mode, where nothing limits the flight. */
    @Nullable
    public static SuitPack.Supply thrusters(Player player) {
        return !player.hasInfiniteMaterials() && WornGear.BACKPACK.worn(player).getItem() instanceof SuitPack pack
                ? pack.supply() : null;
    }
}
