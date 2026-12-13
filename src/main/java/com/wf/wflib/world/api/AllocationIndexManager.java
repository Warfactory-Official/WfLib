package com.wf.wflib.world.api;

import com.wf.wflib.world.WorldSystem;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.level.LevelEvent;


import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import com.wf.wflib.world.alloc.AnomalyCaveQuota;

/** One {@link AllocationIndex} per level. Built on load; compile failure => load fails (wrong world otherwise). */
public final class AllocationIndexManager {

    public static final AllocationIndexManager INSTANCE = new AllocationIndexManager();

    private final Map<ResourceKey<Level>, AllocationIndex> indexes = new ConcurrentHashMap<>();

    private AllocationIndexManager() {}

    public static AllocationIndex get(ServerLevel level) {
        AllocationIndex index = INSTANCE.indexes.get(level.dimension());
        return index != null ? index : INSTANCE.indexes.computeIfAbsent(level.dimension(), k -> build(level));
    }

    @SubscribeEvent
    public void onLevelLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level) {
            get(level);
        }
    }

    @SubscribeEvent
    public void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            indexes.remove(level.dimension());
        }
    }

    private static AllocationIndex build(ServerLevel level) {
        long started = System.nanoTime();
        AllocationIndex index = AllocationIndex.build(level);
        if (!index.isEmpty()) {
            WorldSystem.LOGGER.info("Resource allocation in {}: {} file(s), {}, "
                    + "{} cave field(s) with {} artefact(s), compiled in {} ms", level.dimension().location(),
                    index.sources(), AllocationExtensions.all().stream()
                            .map(e -> index.extension(e).size() + " " + e.key()).toList(),
                    index.caveSlots().size(), index.caveSlots().stream().mapToInt(AnomalyCaveQuota.Slot::artefacts).sum(),
                    (System.nanoTime() - started) / 1_000_000L);
        }
        return index;
    }
}
