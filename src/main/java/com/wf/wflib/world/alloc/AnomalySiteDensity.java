package com.wf.wflib.world.alloc;

import com.wf.wflib.core.api.WFLib;

import com.wf.wflib.world.api.AllocationIndex;
import com.wf.wflib.world.api.AllocationIndexManager;
import com.wf.wflib.world.api.AnomalySiteSystem;
import com.wf.wflib.anomaly.api.AnomalyCaves;
import com.wf.wflib.anomaly.api.AnomalySites;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * WFWorldGen's {@code anomalies} section into WFLib, from the overworld's {@link AllocationIndex}:
 * {@link AnomalySiteSystem} rules -> site density (each tier's sites as much likelier at a place as its rule
 * says; stock (1) without a server); {@code anomaly_caves} -> {@link AnomalyCaves#ALLOCATION} (no server => none).
 */
public final class AnomalySiteDensity {

    private AnomalySiteDensity() {}

    @Nullable
    private static AllocationIndex index() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server == null ? null : AllocationIndexManager.get(server.overworld());
    }

    private static AnomalyCaves.Slot slot(AnomalyCaveQuota.Slot s, int count, long worldSeed) {
        return new AnomalyCaves.Slot(s.index(), count, s.chunkX(), s.chunkZ(), s.tier(), s.artefacts(), s.seed(),
                worldSeed);
    }

    public static void register() {
        AnomalySites.DENSITY.set(WFLib.MODID, (tier, x, z) -> {
            AllocationIndex index = index();
            return index == null ? 1.0 : index.multiplier(AnomalySiteSystem.INSTANCE,
                    AnomalySiteSystem.TARGET_PREFIX + tier, x + 0.5, z + 0.5);
        });
        AnomalyCaves.ALLOCATION.set(WFLib.MODID, new AnomalyCaves.Allocation() {
            @Override
            public AnomalyCaves.Slot at(int chunkX, int chunkZ) {
                AllocationIndex index = index();
                AnomalyCaveQuota.Slot s = index == null ? null : index.caveSlotAt(chunkX, chunkZ);
                return s == null ? null : slot(s, index.caveSlots().size(), ServerLifecycleHooks.getCurrentServer()
                        .overworld().getSeed());
            }

            @Override
            public List<AnomalyCaves.Slot> slots() {
                AllocationIndex index = index();
                if (index == null) {
                    return List.of();
                }
                long seed = ServerLifecycleHooks.getCurrentServer().overworld().getSeed();
                return index.caveSlots().stream().map(s -> slot(s, index.caveSlots().size(), seed)).toList();
            }

            @Override
            public boolean any() {
                AllocationIndex index = index();
                return index != null && !index.caveSlots().isEmpty();
            }
        });
    }
}
