package com.wf.wflib.compat.spacecore;

import com.golem.spacecore.api.terrain.SphereDensity;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.world.api.PlanetFunction;
import com.wf.wflib.world.api.PlanetShapes;

import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Loaded only with Space Core. Mod constructor: Space Core reads generators as soon as registries are filled. */
public final class SpaceCoreCompat {

    private SpaceCoreCompat() {}

    public static void init(IEventBus modBus) {
        var generators = DeferredRegister.create(Registries.CHUNK_GENERATOR, WFLib.MODID);
        generators.register("planet", () -> WarfactoryPlanetGenerator.CODEC);
        generators.register(modBus);
        SphereDensity.register(PlanetFunction.class, (f, planet) -> f.on(SpaceCoreShape.of(planet)));
        PlanetShapes.install(SpaceCoreShape.PROVIDER);
    }
}
