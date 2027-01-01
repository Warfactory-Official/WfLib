package com.wf.wflib.gas.block;

import com.wf.wflib.platform.nbt.Nbt;

import net.minecraft.core.HolderLookup;

import com.wf.wflib.gas.block.GasBlock;
import com.wf.wflib.gas.world.GasStore;
import com.wf.wflib.gas.content.EngineBlockEntities;
import com.wf.wflib.gas.sim.GasTable;
import com.wf.wflib.gas.rules.GasProperties;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

public class GasBlockEntity extends BlockEntity {
   private int amount = GasProperties.maxAmount();

   public GasBlockEntity(BlockPos pos, BlockState state) {
      super((BlockEntityType)EngineBlockEntities.GAS_BLOCK_ENTITY.get(), pos, state);
   }

   public int getAmount() {
      return this.amount;
   }

   public void setAmount(int amount) {
      this.amount = amount;
      this.setChanged();
   }

   @Nullable
   public static GasBlockEntity find(LevelAccessor level, BlockPos pos) {
      if (level.getBlockEntity(pos) instanceof GasBlockEntity gas) {
         if (level instanceof WorldGenRegion region) {
            ChunkAccess chunk = region.getChunk(pos);
            if (chunk.getBlockEntityNbt(pos) != null) {
               chunk.removeBlockEntity(pos);
               chunk.setBlockEntity(gas);
            }
         }

         return gas;
      } else {
         return null;
      }
   }

   protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
      super.saveAdditional(tag, registries);
      tag.putInt("Amount", this.amount);
   }

   protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
      super.loadAdditional(tag, registries);
      this.amount = Nbt.contains(tag, "Amount") ? Nbt.getInt(tag, "Amount") + Nbt.getInt(tag, "PendingDelta") : GasProperties.maxAmount();
   }

   public static void serverTick(Level level, BlockPos pos, BlockState state, GasBlockEntity be) {
      if (level instanceof ServerLevel serverLevel && state.getBlock() instanceof GasBlock gasBlock) {
         int var7 = be.amount;
         level.setBlock(pos, Blocks.AIR.defaultBlockState(), 18);
         if (var7 > 0) {
            GasStore store = GasStore.of(serverLevel);
            int id = GasTable.id(gasBlock.getBehavior());
            store.write(() -> store.grid.give(pos.getX(), pos.getY(), pos.getZ(), id, var7, 0));
         }
      }
   }
}
