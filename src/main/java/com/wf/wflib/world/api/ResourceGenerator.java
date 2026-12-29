package com.wf.wflib.world.api;

import com.google.gson.JsonObject;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Editor "Generate" tab: seeded attempts of a whole wfworld {@code resources} section from tunable params, one
 * loaded into the config. Register in {@link ResourceGenerators} at mod construction.
 */
public interface ResourceGenerator {

    String name();

    /** Tab text above the params box. */
    String hint();

    JsonObject defaultParams();

    /** catalog = system id -> entries, as {@link AllocationSystem#catalog}. */
    Result generate(JsonObject params, JsonObject catalog, List<String> seeds);

    /**
     * {@code resources} of a new world's starting config, a function of the catalog alone (layout follows the level
     * seed). Targets the catalog lacks are dropped by the caller. null => none.
     */
    @Nullable
    default JsonObject defaultResources(JsonObject catalog) {
        return null;
    }

    /** Zones painted into attempt thumbnails as R, G, B; 4th = brightness (land). Null entries unpainted. */
    List<String> thumbnailZones();

    /** Thumbnail colour key. */
    String legend();

    /** {@code resources} = a wfworld config {@code resources} object. */
    record Attempt(JsonObject resources) {}

    record Result(List<Attempt> attempts, String report) {}
}
