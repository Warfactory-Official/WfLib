package com.wf.wflib.gas.client;

import com.wf.wflib.gas.api.GasLook;
import com.wf.wflib.gas.api.RegisteredGas;
import com.wf.wflib.gas.api.VolatileApi;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Gas fluids in tanks and pipes: water sprite, gas tint. */
final class GasFluidClient {
    private static final ResourceLocation STILL = Ids.withDefaultNamespace("block/water_still");
    private static final ResourceLocation FLOWING = Ids.withDefaultNamespace("block/water_flow");

    private GasFluidClient() {
    }

    static void register(RegisterClientExtensionsEvent event) {
        for (RegisteredGas gas : VolatileApi.gases()) {
            if (!gas.hasOwnFluid()) {
                continue;
            }
            GasLook look = gas.behavior().look() == null ? GasLook.DEFAULT : gas.behavior().look();
            int tint = 0xFF000000 | Math.round(look.red() * 255) << 16 | Math.round(look.green() * 255) << 8
                    | Math.round(look.blue() * 255);
            event.registerFluidType(new IClientFluidTypeExtensions() {
                @Override
                public ResourceLocation getStillTexture() {
                    return STILL;
                }

                @Override
                public ResourceLocation getFlowingTexture() {
                    return FLOWING;
                }

                @Override
                public int getTintColor() {
                    return tint;
                }
            }, NeoForgeRegistries.FLUID_TYPES.get(gas.blockId()));
        }
    }
}
