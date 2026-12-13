package com.wf.wflib.world.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Comparator;
import java.util.Map;
import java.util.function.Function;

/**
 * A generator whose picks {@code resource_allocation} rules reweight or decide, registered in
 * {@link AllocationSystems} by the mod owning the generator. The generator reads {@link AllocationIndex}.
 */
public interface AllocationSystem {

    /** Rule/paint {@code system} value and catalog key, e.g. {@code minecraft:placed_feature}. */
    String id();

    /** Authoring name in a wfworld config. */
    String alias();

    /** One target per cell; false => each target rolls independently. */
    default boolean exclusive() {
        return true;
    }

    /** Cell edge in chunks the generator rolls on; > 1 => authorable as {@code resources.grids}. */
    default int grid() {
        return 1;
    }

    /** Cell edge the generator uses right now; an assigned/painted pack authored against another throws. */
    default int liveGrid() {
        return grid();
    }

    /** Zone fields sampled at the cell centre; else at the centre of the cell's min-corner chunk. */
    default boolean sampleCentre() {
        return false;
    }

    boolean knows(RegistryAccess access, String target);

    /** {@code [{id, weight, dimensions, ...}]}; null => no catalog (targets unchecked by the editor). */
    @Nullable
    JsonArray catalog(RegistryAccess access, @Nullable MinecraftServer server);

    /** What the stock roll gave at the chunk, for {@code /wflib_resources at}; null => nothing to report. */
    @Nullable
    default String rolled(ServerLevel level, int chunkX, int chunkZ) {
        return null;
    }

    static JsonObject entry(@Nullable ResourceLocation id, int weight, Collection<String> dimensions) {
        JsonObject o = new JsonObject();
        if (id != null) {
            o.addProperty("id", id.toString());
        }
        o.addProperty("weight", weight);
        JsonArray dims = new JsonArray();
        dimensions.stream().sorted().forEach(dims::add);
        o.add("dimensions", dims);
        return o;
    }

    /** Every entry by id, {@code describe} merged after {@code id}. */
    static <T> JsonArray registry(Registry<T> registry, Function<T, JsonObject> describe) {
        JsonArray out = new JsonArray();
        registry.entrySet().stream()
                .sorted(Comparator.comparing((Map.Entry<ResourceKey<T>, T> e) -> e.getKey().location()))
                .forEach(e -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("id", e.getKey().location().toString());
                    describe.apply(e.getValue()).entrySet().forEach(p -> o.add(p.getKey(), p.getValue()));
                    out.add(o);
                });
        return out;
    }
}
