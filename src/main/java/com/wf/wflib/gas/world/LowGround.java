package com.wf.wflib.gas.world;

import com.wf.wflib.platform.world.Levels;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.function.IntBinaryOperator;
import net.minecraft.world.level.ChunkPos;

final class LowGround {
   static final int UNKNOWN = Integer.MAX_VALUE;
   private static final int CELL_SHIFT = 2;
   private static final int KEEP_TICKS = 200;
   private static final int RINGS = 3;
   private static final int[] DX = new int[]{2, 1, 0, -1, -2, -1, 0, 1};
   private static final int[] DZ = new int[]{0, 1, 2, 1, 0, -1, -2, -1};
   private static final int SKIP_LOWEST = 2;
   private final IntBinaryOperator ground;
   private final Map<Integer, Long2IntOpenHashMap> byRadius = new HashMap<>();
   private long madeAt = Long.MIN_VALUE;

   LowGround(IntBinaryOperator ground) {
      this.ground = ground;
   }

   int rise(int x, int y, int z, int radius, long gameTime) {
      if (gameTime < this.madeAt || gameTime - this.madeAt >= 200L || this.madeAt == Long.MIN_VALUE) {
         this.byRadius.clear();
         this.madeAt = gameTime;
      }

      int cellX = x >> 2;
      int cellZ = z >> 2;
      int low = this.byRadius
         .computeIfAbsent(radius, r -> new Long2IntOpenHashMap())
         .computeIfAbsent(Levels.chunkKey(cellX, cellZ), key -> this.lowest((cellX << 2) + 2, (cellZ << 2) + 2, radius));
      return low == Integer.MAX_VALUE ? 0 : Math.max(0, y - low);
   }

   private int lowest(int x, int z, int radius) {
      int[] low = new int[3];
      Arrays.fill(low, Integer.MAX_VALUE);

      for (int ring = 1; ring <= 3; ring++) {
         for (int side = 0; side < DX.length; side++) {
            float step = radius * ring / 3.0F * (DX[side] != 0 && DZ[side] != 0 ? 0.7071F : 0.5F);
            int found = this.ground.applyAsInt(x + Math.round(DX[side] * step), z + Math.round(DZ[side] * step));

            for (int i = 0; i < low.length; i++) {
               if (found < low[i]) {
                  int pushed = low[i];
                  low[i] = found;
                  found = pushed;
               }
            }
         }
      }

      return low[2];
   }
}
