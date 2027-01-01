package com.wf.wflib.spacesuit.api;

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

    /** Seconds of air / of full thrust used; absent = full. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> AIR_USED =
            DeferredHolder.create(Registries.DATA_COMPONENT_TYPE, Ids.of(WFLib.MODID, "suit_air_used"));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> FUEL_USED =
            DeferredHolder.create(Registries.DATA_COMPONENT_TYPE, Ids.of(WFLib.MODID, "suit_fuel_used"));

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

    public static int airLeft(ItemStack stack, SpaceSuit suit) {
        return Math.max(0, suit.air() - stack.getOrDefault(AIR_USED.get(), 0));
    }

    public static int fuelLeft(ItemStack stack, SpaceSuit.Thrusters thrusters) {
        return Math.max(0, thrusters.fuel() - stack.getOrDefault(FUEL_USED.get(), 0));
    }

    /** May fly: thrusters with fuel, or creative mode. */
    public static boolean flies(Player player) {
        return player.hasInfiniteMaterials() || flies(worn(player), of(worn(player)));
    }

    public static boolean flies(ItemStack stack, @Nullable SpaceSuit suit) {
        return suit != null && suit.thrusters().isPresent() && fuelLeft(stack, suit.thrusters().get()) > 0;
    }

    /** Of the worn suit; null without, and in creative mode, where nothing limits the flight. */
    @Nullable
    public static SpaceSuit.Thrusters thrusters(Player player) {
        SpaceSuit suit = player.hasInfiniteMaterials() ? null : of(worn(player));
        return suit == null ? null : suit.thrusters().orElse(null);
    }
}
