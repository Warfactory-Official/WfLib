package com.wf.wflib.carry.api.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.wflib.core.api.OrderedRegistry;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3fc;

/** Drawn form of a carried item, laid across the body between both hands; none registered => scaled item model. */
@FunctionalInterface
public interface CarryLook {
    OrderedRegistry<CarryLook> LOOKS = OrderedRegistry.create("carry", "carried item looks");

    /** Queried every frame; null: not this look's item, or its model is not loaded yet. */
    @Nullable
    Load load(ItemStack stack);

    /**
     * Load frame: m, +Z front (carrier's left), +Y up.
     *
     * @param front left fist
     * @param rear  right fist
     */
    record Load(Vector3fc front, Vector3fc rear, Body body) {
    }

    @FunctionalInterface
    interface Body {
        /** {@code pose}: load frame -> current pass; {@code hand}: first-person hand pass, else level. */
        void draw(PoseStack pose, MultiBufferSource buffers, int light, boolean hand);
    }
}
