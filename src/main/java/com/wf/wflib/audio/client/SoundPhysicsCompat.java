package com.wf.wflib.audio.client;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/** Sound Physics Remastered: while enabled it owns room reverb and occlusion; its direct filter folds into ours. */
public final class SoundPhysicsCompat {
    public static final String MODID = "sound_physics_remastered";

    /** Direct filter it set on a source. */
    public record Occlusion(float low, float high) {
        public static final Occlusion NONE = new Occlusion(1, 1);
    }

    /** Per thread = per AL context: voice chat plays on its own, source ids overlap. */
    private static final ThreadLocal<Int2ObjectOpenHashMap<Occlusion>> BY_SOURCE =
            ThreadLocal.withInitial(Int2ObjectOpenHashMap::new);
    @Nullable
    private static final Supplier<Boolean> ENABLED = ModList.get().isLoaded(MODID) ? enabledEntry() : null;

    private SoundPhysicsCompat() {
    }

    @SuppressWarnings("unchecked")
    private static Supplier<Boolean> enabledEntry() {
        try {
            Object config = Class.forName("com.sonicether.soundphysics.SoundPhysicsMod").getField("CONFIG").get(null);
            Object entry = config.getClass().getField("enabled").get(config);
            var get = Class.forName("de.maxhenkel.sound_physics_remastered.configbuilder.entry.ConfigEntry")
                    .getMethod("get");
            return () -> {
                try {
                    return (Boolean) get.invoke(entry);
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                }
            };
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Sound Physics Remastered config", e);
        }
    }

    public static boolean active() {
        return ENABLED != null && ENABLED.get();
    }

    public static void environmentSet(int source, float directGain, float directCutoff) {
        BY_SOURCE.get().put(source, new Occlusion(directGain, directCutoff));
    }

    /** Sound thread. */
    public static Occlusion occlusion(int source) {
        return BY_SOURCE.get().getOrDefault(source, Occlusion.NONE);
    }

    /** It skips head-locked sounds: a reused source id still holds the previous sound's filter. */
    public static void forget(int source) {
        BY_SOURCE.get().remove(source);
    }
}
