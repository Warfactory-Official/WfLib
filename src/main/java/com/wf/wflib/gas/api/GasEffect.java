package com.wf.wflib.gas.api;

import com.wf.wflib.gas.rules.IdList;

public record GasEffect(IdList entities, float minFraction, int every, String potion, int amplifier, int ticks, float damage, String damageType, int fireSeconds) {
   public static final String DEFAULT_DAMAGE = "minecraft:magic";
   static final GasEffect NOTHING = new GasEffect(IdList.ANY, 0.0F, 1, null, 0, 0, 0.0F, "minecraft:magic", 0);

   public static GasEffect potion(String effect, int level, int seconds) {
      return NOTHING.withPotion(effect, level - 1, seconds * 20);
   }

   public static GasEffect damage(float damage) {
      return NOTHING.withDamage(damage, "minecraft:magic");
   }

   public static GasEffect fire(int seconds) {
      return NOTHING.withFire(seconds);
   }

   public GasEffect entities(String... entities) {
      return this.entities(IdList.of(entities));
   }

   GasEffect entities(IdList entities) {
      return new GasEffect(entities, this.minFraction, this.every, this.potion, this.amplifier, this.ticks, this.damage, this.damageType, this.fireSeconds);
   }

   public GasEffect minFraction(float minFraction) {
      return new GasEffect(this.entities, minFraction, this.every, this.potion, this.amplifier, this.ticks, this.damage, this.damageType, this.fireSeconds);
   }

   public GasEffect every(int seconds) {
      return new GasEffect(
         this.entities, this.minFraction, Math.max(1, seconds), this.potion, this.amplifier, this.ticks, this.damage, this.damageType, this.fireSeconds
      );
   }

   public GasEffect damageType(String damageType) {
      return this.withDamage(this.damage, damageType);
   }

   GasEffect withPotion(String potion, int amplifier, int ticks) {
      return new GasEffect(this.entities, this.minFraction, this.every, potion, amplifier, ticks, this.damage, this.damageType, this.fireSeconds);
   }

   GasEffect withDamage(float damage, String damageType) {
      return new GasEffect(this.entities, this.minFraction, this.every, this.potion, this.amplifier, this.ticks, damage, damageType, this.fireSeconds);
   }

   GasEffect withFire(int fireSeconds) {
      return new GasEffect(this.entities, this.minFraction, this.every, this.potion, this.amplifier, this.ticks, this.damage, this.damageType, fireSeconds);
   }

   boolean doesNothing() {
      return this.potion == null && this.damage <= 0.0F && this.fireSeconds <= 0;
   }
}
