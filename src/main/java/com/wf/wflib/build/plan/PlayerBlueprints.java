package com.wf.wflib.build.plan;

import com.google.common.hash.Hashing;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.wf.wflib.build.BlueprintLibrary;
import com.wf.wflib.build.api.Blueprint;
import com.wf.wflib.build.api.BlueprintFormat.BlueprintException;
import com.wf.wflib.build.api.BuildJobs;
import com.wf.wflib.platform.nbt.Nbt;
import com.wf.wflib.work.api.WorkData;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Blueprints players made or pasted: {@code <world>/wflib/blueprints/players/<sha256 of the code>}, server thread only. */
public final class PlayerBlueprints extends SavedData {

    /** Leads a name that is a hash here, not a file in the operator's folder. */
    public static final String MARK = "#";
    /** Together, cells; the last one used stays whatever its size. */
    private static final long CACHED_CELLS = 1 << 25;
    private static final int CACHED_HEADS = 256;
    private static final String NAME = "wflib_player_blueprints";

    private final Map<UUID, List<String>> owned = new HashMap<>();
    private final LinkedHashMap<String, Blueprint> cache = new LinkedHashMap<>(16, 0.75F, true);
    private long cachedCells;
    private final Map<String, Head> heads = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Head> eldest) {
            return size() > CACHED_HEADS;
        }
    };

    /** A blueprint without its cells. */
    public record Head(String name, List<BlockState> palette) {
    }

    /** Packed, off the server thread, ready to {@link #add}. */
    public record Packed(Blueprint blueprint, byte[] bytes, String hash, int blocks) {
        public static Packed of(Blueprint blueprint) throws BlueprintException {
            int blocks = blueprint.blocks();
            if (blocks == 0) {
                throw new BlueprintException("nothing in it to build");
            }
            byte[] bytes = encode(blueprint);
            return new Packed(blueprint, bytes, Hashing.sha256().hashBytes(bytes).toString(), blocks);
        }
    }

    public static PlayerBlueprints get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(PlayerBlueprints::new, (tag, registries) -> load(tag)), NAME);
    }

    private static PlayerBlueprints load(CompoundTag tag) {
        PlayerBlueprints data = new PlayerBlueprints();
        for (String owner : Nbt.keys(tag)) {
            List<String> hashes = new ArrayList<>();
            Nbt.getList(tag, owner, Tag.TAG_STRING).forEach(hash -> hashes.add(Nbt.getAsString(hash)));
            data.owned.put(UUID.fromString(owner), hashes);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        owned.forEach((owner, hashes) -> {
            ListTag list = new ListTag();
            hashes.forEach(hash -> list.add(StringTag.valueOf(hash)));
            tag.put(owner.toString(), list);
        });
        return tag;
    }

    private static Path file(MinecraftServer server, String hash) {
        return BlueprintLibrary.directory(server).resolve("players").resolve(hash);
    }

    public static byte[] encode(Blueprint blueprint) throws BlueprintException {
        List<String> states = blueprint.palette().stream().skip(1).map(BlockStateParser::serialize).toList();
        Vec3i size = blueprint.size();
        return BlueprintCode.encode(new BlueprintCode.Raw(blueprint.name(), size.getX(), size.getY(), size.getZ(), states,
                blueprint.cells(), blueprint.settings()), BlueprintConfig.limits());
    }

    public static Blueprint decode(byte[] bytes, BlueprintLimits limits) throws BlueprintException {
        BlueprintCode.Raw raw = BlueprintCode.decode(bytes, limits);
        List<BlockState> palette = new ArrayList<>();
        palette.add(Blocks.AIR.defaultBlockState());
        int unresolved = 0;
        for (String state : raw.states()) {
            try {
                palette.add(BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), state, false).blockState());
            } catch (CommandSyntaxException e) {
                palette.add(Blocks.AIR.defaultBlockState());
                unresolved++;
            }
        }
        return new Blueprint(raw.name(), new Vec3i(raw.x(), raw.y(), raw.z()), palette, raw.cells(), 0, unresolved,
                raw.settings());
    }

    /** Written back out by {@link #encode}, so a file never holds bytes a player chose. */
    public BlueprintRef add(MinecraftServer server, UUID owner, Packed packed) throws BlueprintException {
        Blueprint blueprint = packed.blueprint;
        String hash = packed.hash;
        Path file = file(server, hash);
        try {
            if (!Files.exists(file)) {
                Files.createDirectories(file.getParent());
                Path temp = file.resolveSibling(hash + ".tmp");
                Files.write(temp, packed.bytes);
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
            List<String> mine = owned.computeIfAbsent(owner, id -> new ArrayList<>());
            mine.remove(hash);
            mine.add(hash);
            setDirty();
            while (mine.size() > BlueprintConfig.perPlayer() && forgetOldest(server, mine)) {
            }
            remember(hash, blueprint);
        } catch (IOException e) {
            throw new BlueprintException("the server could not store it", e);
        }
        return new BlueprintRef(hash, BlueprintCode.cleanName(blueprint.name()), blueprint.size(), packed.blocks);
    }

    private boolean forgetOldest(MinecraftServer server, List<String> mine) throws IOException {
        for (String hash : mine) {
            if (WorkData.get(server).all().stream()
                    .noneMatch(job -> !job.over() && (MARK + hash).equals(BuildJobs.blueprintOf(job)))) {
                mine.remove(hash);
                if (owned.values().stream().noneMatch(list -> list.contains(hash))) {
                    Blueprint gone = cache.remove(hash);
                    cachedCells -= gone == null ? 0 : gone.volume();
                    heads.remove(hash);
                    Files.deleteIfExists(file(server, hash));
                }
                return true;
            }
        }
        return false;
    }

    private void remember(String hash, Blueprint blueprint) {
        heads.put(hash, new Head(blueprint.name(), blueprint.palette()));
        Blueprint old = cache.put(hash, blueprint);
        cachedCells += blueprint.volume() - (old == null ? 0 : old.volume());
        while (cachedCells > CACHED_CELLS && cache.size() > 1) {
            cachedCells -= cache.pollFirstEntry().getValue().volume();
        }
    }

    public Head head(MinecraftServer server, String hash) throws BlueprintException {
        Head head = heads.get(hash);
        if (head == null) {
            load(server, hash);
            head = heads.get(hash);
        }
        return head;
    }

    /** As stored: what {@link #encode} made of it. */
    public byte[] code(MinecraftServer server, String hash) throws BlueprintException {
        Path file = file(server, BlueprintRef.isHash(hash) ? hash : "none");
        try {
            if (!Files.isRegularFile(file) || Files.size(file) > BlueprintLimits.CEILING.bytes()) {
                throw new BlueprintException("the server no longer has this blueprint");
            }
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new BlueprintException("the server could not read it", e);
        }
    }

    public Blueprint load(MinecraftServer server, String hash) throws BlueprintException {
        Blueprint known = cache.get(hash);
        if (known != null) {
            return known;
        }
        Blueprint blueprint = decode(code(server, hash), BlueprintLimits.CEILING);
        remember(hash, blueprint);
        return blueprint;
    }
}
