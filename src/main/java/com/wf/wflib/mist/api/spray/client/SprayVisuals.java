package com.wf.wflib.mist.api.spray.client;

import com.wf.wflib.mist.api.spray.SprayJet;
import com.wf.wflib.mist.api.spray.SprayJets;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.Fluid;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Client: a mod draws the parcels of its own {@link SprayJets} id itself, in place of their {@link SprayLooks} billboards. */
public interface SprayVisuals {
    Map<ResourceLocation, SprayVisuals> BY_JET = new ConcurrentHashMap<>();

    /**
     * One nozzle shot arrived. Client thread.
     *
     * @param owner   the shooter's entity id
     * @param parcels {@code (x, y, z, vx, vy, vz)} per parcel, blocks and blocks per tick; they fly as {@code jet} says
     */
    void launched(ClientLevel level, int owner, Fluid fluid, SprayJet jet, double[] parcels);

    static void register(ResourceLocation jet, SprayVisuals visuals) {
        BY_JET.put(jet, visuals);
    }

    @Nullable
    static SprayVisuals of(@Nullable ResourceLocation jet) {
        return jet == null ? null : BY_JET.get(jet);
    }
}
