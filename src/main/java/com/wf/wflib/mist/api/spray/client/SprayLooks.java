package com.wf.wflib.mist.api.spray.client;

import com.wf.wflib.core.api.OrderedRegistry;
import com.wf.wflib.mist.api.spray.SprayLook;
import com.wf.wflib.mist.api.spray.SprayPayload;
import com.wf.wflib.mist.api.spray.SprayPayloads;
import com.wf.wflib.mist.api.spray.Sprays;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import org.jetbrains.annotations.Nullable;

/** Client: parcel look per (fluid, burning). First resolver answering wins; else burning => FLAME, gas => cloud. */
public final class SprayLooks {

    @FunctionalInterface
    public interface Resolver {
        @Nullable
        SprayLook look(Fluid fluid, boolean burning);
    }

    public static final OrderedRegistry<Resolver> RESOLVERS = OrderedRegistry.create("mist", "spray looks");

    private SprayLooks() {
    }

    public static SprayLook of(Fluid fluid, boolean burning) {
        for (Resolver r : RESOLVERS.values()) {
            SprayLook look = r.look(fluid, burning);
            if (look != null) {
                return look;
            }
        }
        if (burning) {
            return SprayLook.FLAME;
        }
        SprayPayload payload = SprayPayloads.get(fluid);
        int rgb = (payload != null && payload.color() != -1 ? payload.color()
                : IClientFluidTypeExtensions.of(fluid).getTintColor()) & 0xFFFFFF;
        return Sprays.isGas(fluid) ? SprayLook.cloud(rgb) : SprayLook.drops(rgb);
    }
}
