package com.wf.wflib.warhead.api;

import com.wf.wflib.mist.api.GasCloud;
import com.wf.wflib.mist.api.WFFluids;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Nerve agent: sarin cloud, radius = blast size blocks (unset => {@link #RADIUS}); volatile, short-lived. */
public final class SarinWarhead {
    public static final ResourceLocation ID = Warheads.rl("sarin");
    static final int RADIUS = 5;
    static final int DURATION = 400;

    private SarinWarhead() {
    }

    public static void detonate(WarheadCarrier source, Vec3 pos) {
        if (source.level().isClientSide) {
            return;
        }
        int radius = source.blastSize() > 0 ? Math.round(source.blastSize()) : RADIUS;
        GasCloud.spawn(source.level(), WFFluids.SARIN.get(), pos, radius, GasCloud.DEFAULT_MAX_CELLS, DURATION);
    }
}
