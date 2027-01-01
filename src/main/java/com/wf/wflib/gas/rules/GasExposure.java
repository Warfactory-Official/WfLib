package com.wf.wflib.gas.rules;

import com.wf.wflib.gas.api.GasContact;
import com.wf.wflib.gas.api.GasImmunity;
import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.gas.api.GasBehavior;
import com.wf.wflib.gas.api.GasEffect;
import com.wf.wflib.gas.api.GasExposureEvent;
import com.wf.wflib.gas.api.GasProtection;
import com.wf.wflib.gas.api.GasReading;
import com.wf.wflib.gas.api.VolatileApi;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

public class GasExposure {
   private static final int DAMAGE_INTERVAL_TICKS = 20;
   private static final int AIR_DRAIN = 6;
   private static final int NAUSEA_TICKS = 100;
   private static final String ASPHYXIATION = "wflib:asphyxiation";
   private static final TagKey<EntityType<?>> IMMUNE = TagKey.create(Registries.ENTITY_TYPE, Ids.of(WFLib.MODID, "immune_to_gas"));

   @SubscribeEvent
   public static void onLivingTick(EntityTickEvent.Post event) {
      if (!(event.getEntity() instanceof LivingEntity entity)) {
         return;
      }

      Level level = entity.level();
      if (!level.isClientSide() && GasImmunity.isAffectable(entity)) {
         if (!VolatileApi.mayHoldGas((ServerLevel)level, entity.getX(), entity.getY(), entity.getEyeY(), entity.getZ())) {
            return;
         }

         contact((ServerLevel)level, entity);
         if (entity instanceof Player player) {
            if (player.isCreative() || player.isSpectator()) {
               return;
            }
         } else if (!GasProperties.mobEffectsEnabled()) {
            return;
         }

         BlockPos pos = BlockPos.containing(entity.getEyePosition());
         GasReading reading = VolatileApi.gasesAt((ServerLevel)level, pos);
         if (!reading.isClean()) {
            List<GasReading.Gas> breathed = breathed(entity, reading.gases().stream().filter(gasx -> affects(gasx.behavior(), entity)).toList());
            if (!breathed.isEmpty()) {
               int unbreathable = 0;

               for (GasReading.Gas gas : breathed) {
                  if (!gas.behavior().breathable()) {
                     unbreathable += Math.round(gas.fraction() * GasProperties.maxAmount());
                  }
               }

               int percent = unbreathable * 100 / GasProperties.maxAmount();
               if (unbreathable > 0
                  && entity instanceof Player
                  && percent >= GasProperties.nauseaMinPercent()
                  && entity.tickCount % 20 == 0
                  && !coversFace(entity)) {
                  entity.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 100, 0, false, false, true));
               }

               if (unbreathable > 0 && percent >= GasProperties.asphyxiaMinPercent() && !entity.canBreatheUnderwater()) {
                  int air = entity.getAirSupply() - 6;
                  if (air <= -20) {
                     entity.setAirSupply(0);
                     entity.hurt(damage(level, "wflib:asphyxiation"), 2.0F);
                  } else {
                     entity.setAirSupply(air);
                  }
               }

               if (entity.tickCount % 20 == 0) {
                  for (GasReading.Gas gas : breathed) {
                     if (!NeoForge.EVENT_BUS.post(new GasExposureEvent(entity, gas)).isCanceled()) {
                        GasBehavior behavior = gas.behavior();

                        for (GasEffect effect : behavior.effects()) {
                           if (gas.fraction() >= effect.minFraction() && entity.tickCount / 20 % effect.every() == 0 && effect.entities().has(entity.getType())) {
                              give(entity, effect);
                           }
                        }

                        if (behavior.lethality() > 0.0F) {
                           entity.hurt(level.damageSources().magic(), behavior.lethality());
                        }

                        if (behavior.toxicity() > 0.0F) {
                           int amplifier = Math.round(behavior.toxicity() * gas.fraction() * 2.0F);
                           entity.addEffect(new MobEffectInstance(MobEffects.POISON, 60, amplifier, false, true));
                        }
                     }
                  }
               }
            }
         }
      }
   }

   /** Feet and eyes: a heavy gas lies below the face. The stronger reading of each gas counts. */
   private static void contact(ServerLevel level, LivingEntity entity) {
      if (VolatileApi.contacts().isEmpty() || entity instanceof Player player && player.isCreative()) {
         return;
      }

      BlockPos feet = entity.blockPosition();
      BlockPos eyes = BlockPos.containing(entity.getEyePosition());
      List<GasReading.Gas> gases = VolatileApi.gasesAt(level, feet).gases();
      if (!eyes.equals(feet)) {
         Map<String, GasReading.Gas> strongest = new LinkedHashMap<>();
         for (GasReading.Gas gas : gases) {
            strongest.put(gas.name(), gas);
         }

         for (GasReading.Gas gas : VolatileApi.gasesAt(level, eyes).gases()) {
            strongest.merge(gas.name(), gas, (a, b) -> a.fraction() >= b.fraction() ? a : b);
         }

         gases = List.copyOf(strongest.values());
      }

      for (GasReading.Gas gas : gases) {
         for (GasContact contact : VolatileApi.contacts()) {
            contact.contact(entity, gas);
         }
      }
   }

   private static boolean affects(GasBehavior gas, LivingEntity entity) {
      return gas.entities().has(entity.getType())
         && (!(entity instanceof AbstractGolem) && !entity.getType().is(IMMUNE) || gas.entities().names(entity.getType()));
   }

   private static void give(LivingEntity entity, GasEffect effect) {
      if (effect.potion() != null) {
         BuiltInRegistries.MOB_EFFECT.getHolder(Ids.parse(effect.potion())).ifPresent(
            potion -> entity.addEffect(new MobEffectInstance(potion, effect.ticks(), effect.amplifier(), false, true)));
      }

      if (effect.damage() > 0.0F) {
         entity.hurt(damage(entity.level(), effect.damageType()), effect.damage());
      }

      if (effect.fireSeconds() > 0) {
         entity.igniteForSeconds(effect.fireSeconds());
      }
   }

   private static DamageSource damage(Level level, String type) {
      return level.registryAccess()
         .registryOrThrow(Registries.DAMAGE_TYPE)
         .getHolder(ResourceKey.create(Registries.DAMAGE_TYPE, Ids.parse(type)))
         .<DamageSource>map(DamageSource::new)
         .orElseGet(() -> level.damageSources().magic());
   }

   private static List<GasReading.Gas> breathed(LivingEntity entity, List<GasReading.Gas> gases) {
      List<GasReading.Gas> left = gases;

      for (GasProtection protection : VolatileApi.protections()) {
         List<GasReading.Gas> blocked = null;

         for (GasReading.Gas gas : left) {
            if (protection.blocks(entity, gas)) {
               if (blocked == null) {
                  blocked = new ArrayList<>(2);
               }

               blocked.add(gas);
            }
         }

         if (blocked != null) {
            left = new ArrayList<>(left);
            left.removeAll(blocked);
            if (entity.tickCount % 20 == 0) {
               protection.onBlocked(entity, List.copyOf(blocked));
            }
         }
      }

      return left;
   }

   private static boolean coversFace(LivingEntity entity) {
      for (GasProtection protection : VolatileApi.protections()) {
         if (protection.coversFace(entity)) {
            return true;
         }
      }

      return false;
   }

   private GasExposure() {
   }
}
