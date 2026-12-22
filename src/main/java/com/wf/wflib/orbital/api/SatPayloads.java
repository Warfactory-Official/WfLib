package com.wf.wflib.orbital.api;

import com.wf.wflib.core.api.WFRegistry;
import com.wf.wflib.orbital.payload.InertPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.Set;
import java.util.function.Supplier;
import com.wf.wflib.platform.ids.Ids;

/** The payload registry: a name to a constructor, and nothing about order. */
public final class SatPayloads {

    /** Ballast. What an unrecognised payload id becomes, so a bird with a missing mod is mass, not a crash. */
    public static final ResourceLocation INERT =
            Ids.of("wflib", "inert");
    /** Carries a recon picture between two networks that cannot see each other. */
    public static final ResourceLocation RELAY =
            Ids.of("wflib", "relay");
    /** An orbital radar: contacts over a footprint, into the same picture the ground radars feed. */
    public static final ResourceLocation RECON_RADAR =
            Ids.of("wflib", "recon_radar");
    /** Asteroid mining, and a shuttle to get the hold down. */
    public static final ResourceLocation MINER =
            Ids.of("wflib", "miner");
    /** Kinetic bombardment: ammunition with a flight time, not a cooldown. */
    public static final ResourceLocation RODS =
            Ids.of("wflib", "rods");
    /** The death ray: a long charge, a pass window, and weather that can refuse the shot. */
    public static final ResourceLocation LASER =
            Ids.of("wflib", "laser");
    /** Wide-area survey: a raster built over passes, stale by design, and readable as four products. */
    public static final ResourceLocation IMAGERY =
            Ids.of("wflib", "imagery");
    /** A cheap co-orbital killer. Individually poor; the point is that there are six of them. */
    public static final ResourceLocation HUNTER =
            Ids.of("wflib", "hunter");

    private static final WFRegistry<Supplier<SatPayload>> FACTORIES = WFRegistry.create("orbital", "satellite payloads");

    private SatPayloads() {
    }

    /** Add a payload kind; dup id or registration after freeze throws. */
    public static void register(ResourceLocation id, Supplier<SatPayload> factory) {
        FACTORIES.register(id, factory);
    }

    /**
     * @return true if this id has a factory. Use this rather than testing {@link #create} against null; see
     *      the class note about {@code BuiltInRegistries.get}.
     */
    public static boolean contains(ResourceLocation id) {
        return FACTORIES.containsKey(id);
    }

    /**
     * @return a fresh payload for this id, or an {@link InertPayload} if nothing is registered under it. Never
     *      null: a bird whose mod has been removed is still a bird, and its payload tag is held untouched in case
     *      that mod comes back.
     */
    public static SatPayload create(ResourceLocation id) {
        Supplier<SatPayload> factory = FACTORIES.get(id);
        return factory == null ? new InertPayload() : factory.get();
    }

    public static Set<ResourceLocation> ids() {
        return FACTORIES.ids();
    }
}
