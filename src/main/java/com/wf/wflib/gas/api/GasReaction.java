package com.wf.wflib.gas.api;

import com.wf.wflib.gas.rules.BlockText;
import com.wf.wflib.gas.rules.IdList;

public record GasReaction(
   IdList blocks, IdList gases, int seconds, float minFraction, String becomes, boolean drops, int consumes, String releases, boolean grow
) {
   static GasReaction on(IdList blocks) {
      return new GasReaction(blocks, IdList.ANY, 60, 0.0F, null, false, 0, null, false);
   }

   public static GasReaction on(String... blocks) {
      return on(IdList.ofBlocks(blocks));
   }

   public GasReaction gas(String... gases) {
      return this.gas(IdList.of(gases));
   }

   GasReaction gas(IdList gases) {
      return new GasReaction(this.blocks, gases, this.seconds, this.minFraction, this.becomes, this.drops, this.consumes, this.releases, this.grow);
   }

   public GasReaction seconds(int seconds) {
      return new GasReaction(this.blocks, this.gases, Math.max(1, seconds), this.minFraction, this.becomes, this.drops, this.consumes, this.releases, this.grow);
   }

   public GasReaction minFraction(float minFraction) {
      return new GasReaction(this.blocks, this.gases, this.seconds, minFraction, this.becomes, this.drops, this.consumes, this.releases, this.grow);
   }

   public GasReaction becomes(String block) {
      BlockText.of(block);
      return new GasReaction(this.blocks, this.gases, this.seconds, this.minFraction, block, this.drops, this.consumes, this.releases, this.grow);
   }

   public GasReaction breaks() {
      return new GasReaction(this.blocks, this.gases, this.seconds, this.minFraction, "minecraft:air", true, this.consumes, this.releases, this.grow);
   }

   public GasReaction consumes(int volume) {
      return new GasReaction(this.blocks, this.gases, this.seconds, this.minFraction, this.becomes, this.drops, Math.max(0, volume), this.releases, this.grow);
   }

   public GasReaction releases(String gas) {
      return new GasReaction(this.blocks, this.gases, this.seconds, this.minFraction, this.becomes, this.drops, this.consumes, gas, this.grow);
   }

   public GasReaction grows() {
      return new GasReaction(this.blocks, this.gases, this.seconds, this.minFraction, this.becomes, this.drops, this.consumes, this.releases, true);
   }
}
