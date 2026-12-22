package com.wf.wflib.stream.api;

import com.wf.wflib.core.api.LevelCache;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.nbt.Nbt;

/** Last known position of every {@link com.wf.wflib.stream.api.DetachedBodyHost}, for waking one from unloaded terrain. */
public final class HostWakeupData extends SavedData {

    public static final String FILE_ID = "wflib_host_wakeup";

    // Host entity ticks on region workers write; save/commands on main read.
    private final Map<UUID, Entry> entries = new ConcurrentHashMap<>();

    public record Entry(UUID hostId, ResourceKey<Level> dimension, Vec3 position, long gameTime) {

        public ChunkPos chunk() {
            return new ChunkPos((int) Math.floor(position.x) >> 4, (int) Math.floor(position.z) >> 4);
        }

    }

    private static final LevelCache<HostWakeupData> CACHE = LevelCache.overworld(FILE_ID, factory());

    private static SavedData.Factory<HostWakeupData> factory() {
        return new SavedData.Factory<>(HostWakeupData::new, HostWakeupData::load, null);
    }

    public static HostWakeupData get(MinecraftServer server) {
        return CACHE.get(server);
    }

    private static HostWakeupData load(CompoundTag tag, HolderLookup.Provider registries) {
        HostWakeupData data = new HostWakeupData();
        ListTag list = Nbt.getList(tag, "Hosts", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = Nbt.getCompound(list, i);
            ResourceLocation dimensionId = Ids.tryParse(Nbt.getString(entry, "Dimension"));
            if (dimensionId == null || !Nbt.hasUUID(entry, "Id")) {
                continue;
            }
            UUID id = Nbt.getUUID(entry, "Id");
            data.entries.put(id, new Entry(id,
                    ResourceKey.create(Registries.DIMENSION, dimensionId),
                    new Vec3(Nbt.getDouble(entry, "X"), Nbt.getDouble(entry, "Y"), Nbt.getDouble(entry, "Z")),
                    Nbt.getLong(entry, "GameTime")));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Entry entry : this.entries.values()) {
            CompoundTag element = new CompoundTag();
            Nbt.putUUID(element, "Id", entry.hostId());
            element.putString("Dimension", entry.dimension().location().toString());
            element.putDouble("X", entry.position().x);
            element.putDouble("Y", entry.position().y);
            element.putDouble("Z", entry.position().z);
            element.putLong("GameTime", entry.gameTime());
            list.add(element);
        }
        tag.put("Hosts", list);
        return tag;
    }

    public void put(UUID hostId, ResourceKey<Level> dimension, Vec3 position, long gameTime) {
        Entry previous = this.entries.get(hostId);
        if (previous != null
                && previous.dimension() == dimension
                && previous.position().distanceToSqr(position) < 1.0E-4) {
            return;
        }
        this.entries.put(hostId, new Entry(hostId, dimension, position, gameTime));
        setDirty();
    }

    @Nullable
    public Entry get(UUID hostId) {
        return this.entries.get(hostId);
    }

    public void remove(UUID hostId) {
        if (this.entries.remove(hostId) != null) {
            setDirty();
        }
    }

    public Collection<Entry> all() {
        return this.entries.values();
    }

}
