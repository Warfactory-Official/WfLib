package com.wf.wflib.gas.api;

import com.wf.wflib.core.api.OrderedRegistry;
import net.minecraft.world.entity.Entity;

import java.util.function.Predicate;

/** Entities no gas touches. */
public final class GasImmunity {
    public static final OrderedRegistry<Predicate<Entity>> IMMUNITY =
            OrderedRegistry.create("gas", "gas immunity");

    private GasImmunity() {
    }

    public static boolean isAffectable(Entity entity) {
        if (!entity.isAlive() || entity.isSpectator()) {
            return false;
        }
        for (Predicate<Entity> immune : IMMUNITY.values()) {
            if (immune.test(entity)) {
                return false;
            }
        }
        return true;
    }
}
