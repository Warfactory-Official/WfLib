package com.wf.wflib.colony.api;

import com.wf.wflib.core.api.OrderedRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

/** Other mods' pollution, as glyphids read it: provokes colonies, draws scouts and outposts. Server thread. */
public final class PollutionSources {

    public interface Source {
        /** Pollution over column {@code (x, z)}, in industry-pressure units (1 = one provoking machine), >= 0. */
        double at(ServerLevel level, int x, int z);

        /** Most polluted column within {@code radius} of {@code (x, z)}, y ignored; null = none. */
        @Nullable
        BlockPos hotspot(ServerLevel level, int x, int z, int radius);
    }

    public static final OrderedRegistry<Source> SOURCES = OrderedRegistry.create("colony", "pollution sources");

    private PollutionSources() {
    }

    public static double at(ServerLevel level, int x, int z) {
        double sum = 0D;
        for (Source source : SOURCES.values()) {
            sum += source.at(level, x, z);
        }
        return sum;
    }

    /** Most polluted of the sources' hotspots. */
    @Nullable
    public static BlockPos hotspot(ServerLevel level, int x, int z, int radius) {
        BlockPos best = null;
        double bestValue = 0D;
        for (Source source : SOURCES.values()) {
            BlockPos spot = source.hotspot(level, x, z, radius);
            if (spot != null) {
                double value = at(level, spot.getX(), spot.getZ());
                if (value > bestValue) {
                    best = spot;
                    bestValue = value;
                }
            }
        }
        return best;
    }
}
