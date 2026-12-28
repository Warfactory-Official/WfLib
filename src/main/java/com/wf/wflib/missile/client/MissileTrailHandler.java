package com.wf.wflib.missile.client;

import com.wf.wflib.missile.api.MissileEntity;
import com.wf.wflib.missile.api.MissileModels;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import java.util.Iterator;
import java.util.Set;
import java.util.Collections;
import java.util.WeakHashMap;
import com.wf.wflib.fx.api.FlywheelEffectManager;
import com.wf.wflib.fx.api.InstancedTrailEffect;
import com.wf.wflib.core.api.WFLib;

/** Attaches Flywheel exhaust trails to missiles on the client. */
@EventBusSubscriber(modid = WFLib.MODID, value = Dist.CLIENT)
public final class MissileTrailHandler {
    private static final ResourceLocation SHAHED_136 = MissileModels.rl("shahed");

    /**
     * Weak so a level unload drops anything still queued without this handler tracking the level.
     */
    private static final Set<MissileEntity> PENDING =
            Collections.newSetFromMap(new WeakHashMap<>());

    private MissileTrailHandler() {
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide) return;
        if (!(event.getEntity() instanceof MissileEntity missile)) return;
        if (!FlywheelEffectManager.isAvailable(event.getLevel())) return;

        PENDING.add(missile);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (PENDING.isEmpty()) return;

        Iterator<MissileEntity> waiting = PENDING.iterator();
        while (waiting.hasNext()) {
            MissileEntity missile = waiting.next();
            waiting.remove();

            if (missile.isRemoved() || !missile.isAlive()) continue;

            // Wait for the synced model before excluding the propeller-driven L-16.
            if (SHAHED_136.equals(missile.getModelId())) continue;
            FlywheelEffectManager.spawn(new InstancedTrailEffect(missile));
        }
    }
}
