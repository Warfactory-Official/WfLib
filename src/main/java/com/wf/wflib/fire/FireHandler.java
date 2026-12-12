package com.wf.wflib.fire;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.damage.api.DamageClass;
import com.wf.wflib.damage.api.WFDamageSources;
import com.wf.wflib.fire.api.AshHandler;
import com.wf.wflib.fire.api.FireType;
import com.wf.wflib.fire.api.FireTypes;
import com.wf.wflib.fire.api.FlameCreator;
import com.wf.wflib.fire.api.WFFire;
import com.wf.wflib.fire.api.WFFireData;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * Burns living entities each tick, every burning {@link FireType} on its own counter; routes fire deaths to the
 * cremation effect.
 */
@EventBusSubscriber(modid = WFLib.MODID)
public final class FireHandler {

    private FireHandler() {
    }

    @SubscribeEvent
    public static void tick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity entity) || entity.level().isClientSide) {
            return;
        }
        WFFireData fire = WFFire.get(entity);
        if (!fire.isBurning()) {
            return;
        }
        boolean wet = entity.isInWaterOrRain();
        int stagger = entity.tickCount + entity.getId();
        for (FireType type : FireTypes.all()) {
            int left = fire.getTicks(type);
            if (left <= 0) {
                continue;
            }
            if (wet && !type.survivesWater || entity.fireImmune() && !type.hurtsFireImmune) {
                fire.setTicks(type, 0);
                continue;
            }
            if (type.vanillaFire) {
                entity.setRemainingFireTicks(Math.max(entity.getRemainingFireTicks(), 2));
            }
            if (stagger % type.interval == 0) {
                entity.hurt(WFDamageSources.create(entity.level(), DamageClass.FIRE, null), type.damage);
            }
            float width = entity.getBbWidth();
            FlameCreator.compose(entity.level(),
                    entity.getX() + (entity.getRandom().nextDouble() - 0.5) * width,
                    entity.getY() + entity.getRandom().nextDouble() * entity.getBbHeight(),
                    entity.getZ() + (entity.getRandom().nextDouble() - 0.5) * width, type);
            type.burn.tick(entity, left);
            fire.setTicks(type, left - 1);
        }
    }

    @SubscribeEvent
    public static void death(LivingDeathEvent event) {
        AshHandler.decideGore(event.getEntity(), event.getSource());
    }
}
