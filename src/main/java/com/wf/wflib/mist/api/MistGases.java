package com.wf.wflib.mist.api;

import com.wf.wflib.gas.api.GasFluids;
import com.wf.wflib.gas.api.GasLook;
import com.wf.wflib.gas.api.GasReading;
import com.wf.wflib.gas.api.GasStack;
import com.wf.wflib.gas.api.GasType;
import com.wf.wflib.gas.api.RegisteredGas;
import com.wf.wflib.gas.api.VolatileApi;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.core.api.WFLib;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.material.Fluid;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** The simulated gas standing for each mist fluid. */
public final class MistGases {
    /** fluid id -> gas; written during mod construction only. */
    private static final Map<ResourceLocation, RegisteredGas> BY_FLUID = new ConcurrentHashMap<>();
    /** dye RGB -> smoke of that colour. */
    private static final Map<Integer, RegisteredGas> SMOKES = new HashMap<>();
    private static final Set<String> SMOKE_NAMES = new HashSet<>();
    private static RegisteredGas vapour;

    private MistGases() {
    }

    static void agent(ResourceLocation fluidId, int rgb) {
        BY_FLUID.computeIfAbsent(fluidId, id -> VolatileApi.register(cloud(id + "_gas", rgb == -1 ? 0xC0C0C0 : rgb, density(id))
                .fluid(id.toString())
                .build()));
    }

    /** Smoke, its dye variants and the stand-in for gaseous fluids without a gas of their own. */
    public static void register() {
        ResourceLocation smoke = WFFluids.SMOKE.getId();
        RegisteredGas plain = VolatileApi.register(cloud(smoke + "_gas", 0xB4B4B4, 1.0F).fluid(smoke.toString()).build());
        BY_FLUID.put(smoke, plain);
        SMOKE_NAMES.add(plain.name());
        for (DyeColor dye : DyeColor.values()) {
            int rgb = dye.getTextureDiffuseColor() & 0xFFFFFF;
            RegisteredGas dyed = VolatileApi.register(cloud(smoke + "_gas_" + dye.getName(), rgb, 1.0F).build());
            SMOKES.put(rgb, dyed);
            SMOKE_NAMES.add(dyed.name());
        }
        vapour = VolatileApi.register(cloud(Ids.of(WFLib.MODID, "vapour").toString(), 0xC0C0C0, 0.9F).build());
        VolatileApi.registerContact(MistGases::contact);
    }

    private static GasType.Builder cloud(String name, int rgb, float density) {
        return GasType.builder(name)
                .density(density)
                .cohesion(0.7F)
                .look(GasLook.of((rgb >> 16 & 255) / 255F, (rgb >> 8 & 255) / 255F, (rgb & 255) / 255F, 0.6F));
    }

    /** Relative to air: agents pool. */
    private static float density(ResourceLocation fluid) {
        return fluid.equals(WFFluids.GLYPHID_ACID.getId()) ? 1.4F : 1.1F;
    }

    /** @param tint dye RGB for smoke; -1 = the fluid's own */
    public static RegisteredGas of(Fluid fluid, int tint) {
        RegisteredGas dyed = tint == -1 ? null : SMOKES.get(tint);
        if (dyed != null) {
            return dyed;
        }
        RegisteredGas own = BY_FLUID.get(BuiltInRegistries.FLUID.getKey(fluid));
        if (own != null) {
            return own;
        }
        GasStack linked = GasFluids.toGas(new net.neoforged.neoforge.fluids.FluidStack(fluid, 1));
        if (!linked.isEmpty()) {
            for (RegisteredGas gas : VolatileApi.gases()) {
                if (gas.behavior() == linked.gas()) {
                    return gas;
                }
            }
        }
        return vapour;
    }

    public static boolean isSmoke(GasReading.Gas gas) {
        return SMOKE_NAMES.contains(gas.name());
    }

    private static void contact(LivingEntity entity, GasReading.Gas gas) {
        String id = gas.behavior().fluid();
        if (id == null) {
            return;
        }
        MistEffect effect = MistEffects.get(BuiltInRegistries.FLUID.get(Ids.parse(id)));
        if (effect != null) {
            effect.affect((net.minecraft.server.level.ServerLevel) entity.level(), entity,
                    Math.min(1.0, gas.fraction()));
        }
    }
}
