package com.wf.wflib.gas.world;

import com.wf.wflib.platform.nbt.Nbt;
import com.wf.wflib.gas.api.GasWhen;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Days it rained before sunset. */
final class RainLog extends SavedData {
    private static final String NAME = "wflib_gas_rain";
    private static final String KEY = "days";
    private static final long SUNSET = 12000L;
    private static final int KEPT_DAYS = 3;
    private static final SavedData.Factory<RainLog> FACTORY = new SavedData.Factory<>(RainLog::new, RainLog::load);
    private final LongOpenHashSet rainy = new LongOpenHashSet();

    static RainLog of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    private static RainLog load(CompoundTag tag, HolderLookup.Provider registries) {
        RainLog log = new RainLog();
        for (long day : Nbt.getLongArray(tag, KEY)) {
            log.rainy.add(day);
        }
        return log;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        Nbt.putLongArray(tag, KEY, this.rainy.toLongArray());
        return tag;
    }

    void rained(long dayTime) {
        long today = Math.floorDiv(dayTime - SUNSET, 24000L);
        if (this.rainy.add(today)) {
            this.rainy.removeIf(day -> day < today - KEPT_DAYS);
            this.setDirty();
        }
    }

    boolean before(long dayTime) {
        return this.rainy.contains(GasWhen.day(dayTime) - 1L);
    }
}
