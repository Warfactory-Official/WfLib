package com.wf.wflib.gas.rules;

import com.wf.wflib.gas.block.GasBlock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class GasFillable {
   private static final double MAX_FILLABLE_VOLUME = 0.5;
   private static final Map<BlockState, Boolean> THIN_CACHE = new ConcurrentHashMap<>();

   private GasFillable() {
   }

   public static boolean isFillable(BlockGetter level, BlockPos pos, BlockState state) {
      if (state.isAir()) {
         return true;
      }

      if (state.getBlock() instanceof GasBlock) {
         return false;
      }

      if (!state.getFluidState().isEmpty()) {
         return false;
      }

      if (state.isCollisionShapeFullBlock(level, pos)) {
         return false;
      }

      if (!(state.getBlock() instanceof DoorBlock) && !(state.getBlock() instanceof TrapDoorBlock) && !(state.getBlock() instanceof FenceGateBlock)) {
         Boolean thin = THIN_CACHE.get(state);
         if (thin == null) {
            VoxelShape shape = state.getCollisionShape(level, pos);
            boolean wall = !(state.getBlock() instanceof FenceBlock) && !(state.getBlock() instanceof LadderBlock) && spansWholeFace(shape);
            thin = !wall && occupiedVolume(shape) < 0.5;
            THIN_CACHE.put(state, thin);
         }

         return thin;
      } else {
         return state.hasProperty(BlockStateProperties.OPEN) && (Boolean)state.getValue(BlockStateProperties.OPEN);
      }
   }

   private static boolean spansWholeFace(VoxelShape shape) {
      double[] bounds = new double[]{1.0, 0.0, 1.0, 0.0};
      boolean[] any = new boolean[]{false};
      shape.forAllBoxes((x1, y1, z1, x2, y2, z2) -> {
         if (Math.max(y1, 0.0) <= 0.01 && Math.min(y2, 1.0) >= 0.99) {
            any[0] = true;
            bounds[0] = Math.min(bounds[0], Math.max(x1, 0.0));
            bounds[1] = Math.max(bounds[1], Math.min(x2, 1.0));
            bounds[2] = Math.min(bounds[2], Math.max(z1, 0.0));
            bounds[3] = Math.max(bounds[3], Math.min(z2, 1.0));
         }
      });
      return any[0] && (bounds[0] <= 0.01 && bounds[1] >= 0.99 || bounds[2] <= 0.01 && bounds[3] >= 0.99);
   }

   private static double occupiedVolume(VoxelShape shape) {
      double[] volume = new double[]{0.0};
      shape.forAllBoxes((x1, y1, z1, x2, y2, z2) -> {
         double dx = Math.min(x2, 1.0) - Math.max(x1, 0.0);
         double dy = Math.min(y2, 1.0) - Math.max(y1, 0.0);
         double dz = Math.min(z2, 1.0) - Math.max(z1, 0.0);
         if (dx > 0.0 && dy > 0.0 && dz > 0.0) {
            volume[0] += dx * dy * dz;
         }
      });
      return volume[0];
   }
}
