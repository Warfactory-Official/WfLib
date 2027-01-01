package com.wf.wflib.gas.api;

import com.wf.wflib.platform.ids.Ids;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.registries.BuiltInRegistries;

public final class RegisteredGas {
   private final String name;
   private final GasBehavior behavior;
   private final boolean hasCanister;

   RegisteredGas(String name, GasBehavior behavior, boolean hasCanister) {
      this.name = name;
      this.behavior = behavior;
      this.hasCanister = hasCanister;
   }

   public String name() {
      return this.name;
   }

   public GasBehavior behavior() {
      return this.behavior;
   }

   public ResourceLocation blockId() {
      return Ids.parse(this.name);
   }

   public ResourceLocation canisterId() {
      return this.blockId().withSuffix("_canister");
   }

   public boolean hasCanister() {
      return this.hasCanister;
   }

   public boolean hasOwnFluid() {
      return this.name.equals(this.behavior.fluid());
   }

   public Block block() {
      return BuiltInRegistries.BLOCK.get(this.blockId());
   }

   public Item canister() {
      if (!this.hasCanister) {
         throw new IllegalStateException("Gas " + this.name + " has no canister: add .canister() to its GasType builder");
      } else {
         return BuiltInRegistries.ITEM.get(this.canisterId());
      }
   }
}
