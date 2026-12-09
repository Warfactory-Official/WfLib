package com.wf.wflib.backpack.api;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Predicate;

/**
 * @param slots         0..{@link Backpacks#MAX_SLOTS}
 * @param emptyKg       own mass
 * @param maxLoadKg     contents cap (wfweight kg, before {@code contentWeight}); 0 = none
 * @param contentWeight share of contents mass the wearer carries, [0, 1]
 * @param limits        per-kind count caps
 * @param pouches       leading slots in order; slots past them take anything
 */
public record BackpackSpec(int slots, double emptyKg, double maxLoadKg, double contentWeight, List<Limit> limits,
                           List<Pouch> pouches) {

    public BackpackSpec {
        if (slots < 0 || slots > Backpacks.MAX_SLOTS) {
            throw new IllegalArgumentException("backpack slots 0.." + Backpacks.MAX_SLOTS + ": " + slots);
        }
        if (contentWeight < 0 || contentWeight > 1 || maxLoadKg < 0 || emptyKg < 0) {
            throw new IllegalArgumentException("backpack weights: " + emptyKg + " / " + maxLoadKg + " / " + contentWeight);
        }
        if (pouches.stream().mapToInt(Pouch::count).sum() > slots) {
            throw new IllegalArgumentException("pouches exceed " + slots + " slots");
        }
        limits = List.copyOf(limits);
        pouches = List.copyOf(pouches);
    }

    /** Pouch holding {@code slot}; null = general slot. */
    @Nullable
    public Pouch pouchAt(int slot) {
        for (Pouch p : pouches) {
            if (slot < p.count) {
                return p;
            }
            slot -= p.count;
        }
        return null;
    }

    /** At most {@code max} stacks matching {@code matches}; {@code name} shown when refused. */
    public record Limit(Predicate<ItemStack> matches, int max, Component name) {
    }

    /**
     * {@code count} slots taking only {@code accepts}.
     *
     * @param armor contents worn as armour layers behind a {@link WornGear#CARRIER} (plate pockets)
     */
    public record Pouch(int count, Predicate<ItemStack> accepts, boolean armor, Component name) {
        public Pouch {
            if (count < 1) {
                throw new IllegalArgumentException("pouch count " + count);
            }
        }
    }
}
