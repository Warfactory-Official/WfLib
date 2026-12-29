package com.wf.wflib.gas.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.bus.api.Event;

public final class GasReactionEvent extends Event implements ICancellableEvent {
   private final ServerLevel level;
   private final BlockPos pos;
   private final BlockState state;
   private final String gasId;
   private final GasReaction reaction;

   public GasReactionEvent(ServerLevel level, BlockPos pos, BlockState state, String gasId, GasReaction reaction) {
      this.level = level;
      this.pos = pos;
      this.state = state;
      this.gasId = gasId;
      this.reaction = reaction;
   }

   public ServerLevel getLevel() {
      return this.level;
   }

   public BlockPos getPos() {
      return this.pos;
   }

   public BlockState getState() {
      return this.state;
   }

   public String getGasId() {
      return this.gasId;
   }

   public GasReaction getReaction() {
      return this.reaction;
   }
}
