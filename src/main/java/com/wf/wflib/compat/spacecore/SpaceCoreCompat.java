package com.wf.wflib.compat.spacecore;

import com.golem.spacecore.api.planet.PlanetEvent;
import com.golem.spacecore.api.terrain.SphereDensity;

import com.wf.wflib.core.api.EdgeCrosser;
import com.wf.wflib.core.api.Ground;
import com.wf.wflib.core.api.ServerTicks;
import com.wf.wflib.core.api.Surroundings;
import com.wf.wflib.core.api.TickOrder;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.world.api.PlanetFunction;
import com.wf.wflib.world.api.PlanetShapes;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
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
        Ground.install(SpaceCoreGround::of);
        Surroundings.install(SpaceCoreSurroundings::of);
        if (WFSystems.enabled("spacesuit")) {
            SpaceCoreSuits.init();
        }
        ServerTicks.LEVEL_POST.register(Ids.of(WFLib.MODID, "edges"), TickOrder.EDGES, ConvoyCrossing::tick);
        ServerTicks.LEVEL_POST.register(Ids.of(WFLib.MODID, "space_crossing"), TickOrder.SPACE_CROSSING, SpaceCrossing::tick);
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent event) ->
                ConvoyCrossing.joined(event.getEntity(), event.getLevel()));
        NeoForge.EVENT_BUS.addListener((EntityLeaveLevelEvent event) ->
                ConvoyCrossing.left(event.getEntity(), event.getLevel()));
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> {
            if (event.getLevel() instanceof Level level) {
                ConvoyCrossing.forget(level);
            }
        });
        NeoForge.EVENT_BUS.addListener((PlanetEvent.EntityCrossed event) -> {
            if (event.entity() instanceof EdgeCrosser crosser) {
                crosser.crossed(SpaceCoreGround.turn(event.map()));
            }
        });
    }
}
