package com.wf.wflib.gas.rules;

import com.wf.wflib.gas.block.GasBlock;
import com.wf.wflib.gas.block.GasBlockEntity;
import com.wf.wflib.gas.world.GasStore;
import com.wf.wflib.gas.sim.GasTable;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public class GasSpawner {
   private static final int MAX_CELLS = 8192;

   public static GasSpawner.Result spawnPocket(LevelAccessor level, BlockPos origin, Block gasBlock, int amount) {
      int minX = Integer.MIN_VALUE;
      int maxX = Integer.MAX_VALUE;
      int minZ = Integer.MIN_VALUE;
      int maxZ = Integer.MAX_VALUE;
      if (level instanceof WorldGenRegion region) {
         ChunkPos center = region.getCenter();
         minX = center.x - 1 << 4;
         maxX = (center.x + 1 << 4) + 15;
         minZ = center.z - 1 << 4;
         maxZ = (center.z + 1 << 4) + 15;
      }

      GasStore store = level instanceof ServerLevel serverLevel ? GasStore.of(serverLevel) : null;
      int gasId = GasTable.id(((GasBlock)gasBlock).getBehavior());
      int remaining = amount;
      int cellsFilled = 0;
      Set<BlockPos> visited = new HashSet<>();
      ArrayDeque<BlockPos> frontier = new ArrayDeque<>();
      visited.add(origin);
      frontier.add(origin);

      while (remaining > 0 && !frontier.isEmpty() && visited.size() < 8192) {
         BlockPos pos = frontier.poll();
         BlockState state = level.getBlockState(pos);
         boolean isGasHere = store == null ? state.is(gasBlock) : store.grid.amountOf(pos.getX(), pos.getY(), pos.getZ(), gasId) > 0;
         if (isGasHere || GasFillable.isFillable(level, pos, state)) {
            boolean isDecoration = !isGasHere && !state.isAir();
            int existing = 0;
            if (store != null) {
               existing = store.grid.cellTotal(pos.getX(), pos.getY(), pos.getZ());
            } else if (isGasHere) {
               GasBlockEntity existingGas = GasBlockEntity.find(level, pos);
               existing = existingGas == null ? 0 : existingGas.getAmount();
            }

            int room = GasProperties.maxAmount() - existing;
            int give = Math.min(remaining, room);
            if (give > 0 && (!isDecoration || store != null)) {
               if (store != null) {
                  BlockPos at = pos;
                  int put = give;
                  GasStore target = store;
                  target.write(() -> target.grid.give(at.getX(), at.getY(), at.getZ(), gasId, put, 0));
               } else {
                  if (!isGasHere && !level.setBlock(pos, gasBlock.defaultBlockState(), 3)) {
                     continue;
                  }

                  GasBlockEntity gas = GasBlockEntity.find(level, pos);
                  if (gas != null) {
                     gas.setAmount(existing + give);
                  }
               }

               remaining -= give;
               cellsFilled++;
            }

            for (Direction dir : Direction.values()) {
               BlockPos next = pos.relative(dir);
               if (next.getX() >= minX
                  && next.getX() <= maxX
                  && next.getZ() >= minZ
                  && next.getZ() <= maxZ
                  && !level.isOutsideBuildHeight(next)
                  && visited.add(next)) {
                  frontier.add(next);
               }
            }
         }
      }

      return new GasSpawner.Result(cellsFilled, remaining);
   }

   private GasSpawner() {
   }

   public record Result(int cellsFilled, int remaining) {
   }
}
