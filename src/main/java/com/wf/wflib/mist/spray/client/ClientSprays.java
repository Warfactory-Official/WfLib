package com.wf.wflib.mist.spray.client;

import com.wf.wflib.core.api.WFLib;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import com.wf.wflib.mist.api.spray.SprayJet;
import com.wf.wflib.mist.api.spray.SprayJets;
import com.wf.wflib.mist.api.spray.SprayPayload;
import com.wf.wflib.mist.api.spray.SprayPayloads;
import com.wf.wflib.mist.api.spray.client.SprayLooks;
import com.wf.wflib.mist.api.spray.client.SprayVisuals;
import com.wf.wflib.mist.spray.SprayBatch;
import com.wf.wflib.mist.spray.SprayPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.jetbrains.annotations.Nullable;
import java.util.concurrent.ThreadLocalRandom;

/** Client replay of server parcels from {@link SprayPacket}: same physics, no contacts. */
@EventBusSubscriber(modid = WFLib.MODID, value = Dist.CLIENT)
public final class ClientSprays {

    static final SprayBatch BATCH = new SprayBatch();
    @Nullable
    private static ClientLevel level;

    private ClientSprays() {
    }

    public static void accept(SprayPacket p) {
        ClientLevel now = Minecraft.getInstance().level;
        if (now == null) {
            return;
        }
        sync(now);
        Fluid fluid = BuiltInRegistries.FLUID.get(p.fluid());
        SprayJet jet = SprayJets.of(p.jet(), fluid);
        SprayPayload payload = SprayPayloads.get(fluid);
        double[] w = p.parcels();
        SprayVisuals visuals = SprayVisuals.of(p.jet());
        if (visuals != null) {
            visuals.launched(now, p.owner(), fluid, jet, w);
        }
        for (int k = 0; k < w.length; k += 6) {
            int i = BATCH.add(w[k], w[k + 1], w[k + 2], w[k + 3], w[k + 4], w[k + 5], jet, fluid, payload, null,
                    p.owner(), p.lit());
            BATCH.look[i] = visuals == null ? SprayLooks.of(fluid, p.lit()) : null;
            BATCH.spin[i] = ThreadLocalRandom.current().nextFloat() * 2F - 1F;
        }
    }

    private static void sync(ClientLevel now) {
        if (now != level) {
            BATCH.clear();
            level = now;
        }
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            BATCH.clear();
            level = null;
            return;
        }
        sync(mc.level);
        if (mc.isPaused() || BATCH.size == 0) {
            return;
        }
        for (int i = 0; i < BATCH.size; ) {
            if (step(mc.level, i)) {
                i++;
            } else {
                BATCH.remove(i);
            }
        }
        IntArrayList mixed = BATCH.mix();
        for (int k = 0; k < mixed.size(); k++) {
            int i = mixed.getInt(k);
            BATCH.look[i] = SprayLooks.of(BATCH.fluid[i], BATCH.burning[i]);
        }
    }

    private static boolean step(ClientLevel level, int i) {
        if (!BATCH.age(i)) {
            return false;
        }
        BlockHitResult hit = BATCH.move(level, i);
        if (hit != null && !BATCH.land(level, i, hit)) {
            return false;
        }
        boolean was = BATCH.burning[i];
        BATCH.drift(level, i);
        if (BATCH.burning[i] != was) {
            BATCH.look[i] = SprayLooks.of(BATCH.fluid[i], BATCH.burning[i]);
        }
        return true;
    }
}
