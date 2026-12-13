package com.wf.wflib.world.api;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Extra top-level list in {@code resource_allocation} and in a wfworld config's {@code resources}, owned by a
 * dependent; {@link AllocationIndex#extension} hands the compiled values back. Register in
 * {@link AllocationExtensions} at mod construction.
 */
public interface AllocationExtension<T> {

    /** JSON key, e.g. {@code deposit_nodes}. */
    String key();

    /** One file's entries for {@code dimension}; {@code strict} => unknown references throw. */
    List<T> compile(String source, List<JsonElement> entries, ResourceKey<Level> dimension, RegistryAccess access,
            boolean strict);

    /** Authoring checks; catalog = system id -> known target ids, null => targets unchecked. */
    void validate(List<JsonObject> entries, @Nullable Map<String, ? extends Set<String>> catalog,
            Consumer<String> problems);

    /** Editor field placeholder. */
    String hint();

    /** Editor map marker for entries with {@code x}, {@code z}; 0 => none. */
    default int markerArgb() {
        return 0;
    }
}
