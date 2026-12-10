package com.wf.wflib.armor.api.exo;

import java.util.HashSet;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;

/**
 * Exoskeleton capabilities of one garment.
 *
 * @param powered / unpowered  stats by power state; unpowered ignored while energy is disabled
 * @param drawPerSecond        energy per second in the configured unit, while worn
 * @param battery / belt       popup slots offered
 * @param repairTags           item tags that repair parts
 * @param cell                 internal charge instead of a battery slot; null = none
 */
public record ExoSpec(ExoStats powered, ExoStats unpowered, double drawPerSecond, List<ExoPart> parts,
                      boolean battery, boolean belt, Set<ResourceLocation> repairTags, @Nullable Cell cell) {
    /**
     * Charge stored on the garment, FE; absent component = full.
     *
     * @param chargeRate FE/t accepted through the item energy capability
     * @param perDamage  FE drained per point of damage taken while worn
     */
    public record Cell(long capacity, long chargeRate, long perDamage) {
        public Cell {
            if (capacity <= 0 || chargeRate < 0 || perDamage < 0) {
                throw new IllegalArgumentException("exo cell " + capacity + "/" + chargeRate + "/" + perDamage);
            }
        }
    }

    public static final ResourceLocation EXOSKELETON = ResourceLocation.fromNamespaceAndPath("wflib", "exoskeleton");
    public static final ResourceLocation HEAVY = ResourceLocation.fromNamespaceAndPath("wflib", "armor/heavy");

    public ExoSpec {
        if (drawPerSecond < 0) {
            throw new IllegalArgumentException("drawPerSecond " + drawPerSecond);
        }
        if (battery && cell != null) {
            throw new IllegalArgumentException("battery and cell");
        }
        parts = List.copyOf(parts);
        repairTags = repairTags.isEmpty() ? Set.of(EXOSKELETON, HEAVY) : Set.copyOf(repairTags);
        HashSet<String> ids = new HashSet<>();
        for (ExoPart p : parts) {
            if (!ids.add(p.id())) {
                throw new IllegalArgumentException("duplicate exo part " + p.id());
            }
        }
    }

    /** Energy-gated: battery slot or internal cell. */
    public boolean draws() {
        return battery || cell != null;
    }

    public boolean hasSlots() {
        return battery || belt;
    }

    public int partIndex(String id) {
        for (int i = 0; i < parts.size(); i++) {
            if (parts.get(i).id().equals(id)) {
                return i;
            }
        }
        return -1;
    }
}
