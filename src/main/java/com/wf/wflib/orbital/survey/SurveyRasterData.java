package com.wf.wflib.orbital.survey;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.wf.wflib.orbital.api.SurveyTile;
import com.wf.wflib.platform.nbt.Nbt;

public final class SurveyRasterData extends SavedData {

    public static final String NAME = "wflib_orbital_survey";
    private static final int MAX_TILES_PER_NET = 64;

    private final Map<Long, Map<Long, SurveyTile>> byNet = new LinkedHashMap<>();

    public static SurveyRasterData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(SurveyRasterData::new, (tag, registries) -> load(tag)), NAME);
    }

    public SurveyTile tile(long netId, int tileX, int tileZ) {
        Map<Long, SurveyTile> tiles = byNet.computeIfAbsent(netId, k -> new LinkedHashMap<>());
        SurveyTile tile = tiles.get(SurveyTile.key(tileX, tileZ));
        if (tile == null) {
            tile = new SurveyTile(tileX, tileZ);
            tiles.put(SurveyTile.key(tileX, tileZ), tile);
            while (tiles.size() > MAX_TILES_PER_NET) {
                tiles.remove(tiles.keySet().iterator().next());
            }
            setDirty();
        }
        return tile;
    }

    @Nullable
    public SurveyTile existing(long netId, int tileX, int tileZ) {
        Map<Long, SurveyTile> tiles = byNet.get(netId);
        return tiles == null ? null : tiles.get(SurveyTile.key(tileX, tileZ));
    }

    public List<SurveyTile> tiles(long netId) {
        Map<Long, SurveyTile> tiles = byNet.get(netId);
        return tiles == null ? List.of() : new ArrayList<>(tiles.values());
    }

    public int tileCount(long netId) {
        Map<Long, SurveyTile> tiles = byNet.get(netId);
        return tiles == null ? 0 : tiles.size();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag nets = new ListTag();
        for (Map.Entry<Long, Map<Long, SurveyTile>> entry : byNet.entrySet()) {
            if (entry.getValue().isEmpty()) {
                continue;
            }
            CompoundTag net = new CompoundTag();
            net.putLong("Net", entry.getKey());
            ListTag tiles = new ListTag();
            for (SurveyTile tile : entry.getValue().values()) {
                tiles.add(tile.save());
            }
            net.put("Tiles", tiles);
            nets.add(net);
        }
        tag.put("Nets", nets);
        return tag;
    }

    private static SurveyRasterData load(CompoundTag tag) {
        SurveyRasterData raster = new SurveyRasterData();
        ListTag nets = Nbt.getList(tag, "Nets", Tag.TAG_COMPOUND);
        for (int i = 0; i < nets.size(); i++) {
            CompoundTag net = Nbt.getCompound(nets, i);
            Map<Long, SurveyTile> tiles = new LinkedHashMap<>();
            ListTag list = Nbt.getList(net, "Tiles", Tag.TAG_COMPOUND);
            for (int j = 0; j < list.size(); j++) {
                SurveyTile tile = SurveyTile.load(Nbt.getCompound(list, j));
                tiles.put(SurveyTile.key(tile.tileX(), tile.tileZ()), tile);
            }
            raster.byNet.put(Nbt.getLong(net, "Net"), tiles);
        }
        return raster;
    }
}
