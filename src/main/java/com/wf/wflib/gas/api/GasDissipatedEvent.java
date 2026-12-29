package com.wf.wflib.gas.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.Event;

public final class GasDissipatedEvent extends Event {
   private final ServerLevel level;
   private final BlockPos pos;
   private final GasStack gas;
   private final String id;
   private final GasDissipatedEvent.Cause cause;

   public GasDissipatedEvent(ServerLevel level, BlockPos pos, GasStack gas, GasDissipatedEvent.Cause cause) {
      this.level = level;
      this.pos = pos;
      this.gas = gas;
      this.id = gas.id();
      this.cause = cause;
   }

   public ServerLevel getLevel() {
      return this.level;
   }

   public BlockPos getPos() {
      return this.pos;
   }

   public ChunkPos getChunk() {
      return new ChunkPos(this.pos);
   }

   public GasBehavior getGas() {
      return this.gas.gas();
   }

   public String getGasId() {
      return this.id;
   }

   public int getAmount() {
      return this.gas.amount();
   }

   public GasDissipatedEvent.Cause getCause() {
      return this.cause;
   }

   public enum Cause {
      SKY,
      AIR,
      BURNED,
      EVAPORATED;
   }
}
