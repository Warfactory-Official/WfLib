package com.wf.wflib.gas.api;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import com.wf.wflib.gas.sim.GasGrid;
import com.wf.wflib.gas.sim.GasTable;
import com.wf.wflib.gas.sim.GasSection;
import com.wf.wflib.gas.rules.GasProperties;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;

final class GasReader {
   private GasReader() {
   }

   static GasReading read(GasGrid grid, int x, int y, int z) {
      GasSection section = grid.section(x, y, z);
      int first = section == null ? -1 : section.slot(x, y, z);
      if (first < 0) {
         return GasReading.CLEAN;
      }

      List<GasReading.Gas> gases = new ArrayList<>(2);
      long total = 0L;
      long heat = 0L;

      for (int s = first; s >= 0; s = section.next[s]) {
         gases.add(gas(section, s));
         total += section.amount[s];
         heat += (long)section.amount[s] * section.heat[s];
      }

      int celsius = 20 + (total == 0L ? 0 : (int)(heat / total));
      return new GasReading(List.copyOf(gases), Math.max(1.0F, (float)total / GasProperties.maxAmount()), celsius);
   }

   static float heat(GasGrid grid, int x, int y, int z) {
      GasSection section = grid.section(x, y, z);
      long total = 0L;
      long heat = 0L;

      for (int s = section == null ? -1 : section.slot(x, y, z); s >= 0; s = section.next[s]) {
         total += section.amount[s];
         heat += (long)section.amount[s] * section.heat[s];
      }

      return (float)heat / (float)Math.max(GasProperties.maxAmount(), total);
   }

   private static final double SIGHT_STEP = 0.5;

   /** Read-only: peeks sections, safe off the owner thread. */
   static double lengthThrough(GasGrid grid, Vec3 from, Vec3 to, Predicate<GasReading.Gas> wanted, double enough) {
      double length = from.distanceTo(to);
      int steps = (int)Math.ceil(length / SIGHT_STEP);
      if (steps == 0) {
         return 0.0;
      }

      double stride = length / steps;
      double inside = 0.0;
      for (int i = 0; i < steps && inside < enough; i++) {
         double t = (i + 0.5) / steps;
         int x = Mth.floor(Mth.lerp(t, from.x, to.x));
         int y = Mth.floor(Mth.lerp(t, from.y, to.y));
         int z = Mth.floor(Mth.lerp(t, from.z, to.z));
         GasSection section = grid.peek(x >> 4, y >> 4, z >> 4);
         for (int s = section == null ? -1 : section.slot(x, y, z); s >= 0; s = section.next[s]) {
            if (wanted.test(gas(section, s))) {
               inside += stride;
               break;
            }
         }
      }

      return inside;
   }

   static Optional<GasHit> nearest(GasGrid grid, BlockPos center, int radius, Predicate<GasHit> condition) {
      return Optional.ofNullable(
         CellSearch.nearest(
            center.getX(),
            center.getY(),
            center.getZ(),
            radius,
            (sx, sy, sz) -> grid.section(sx << 4, sy << 4, sz << 4) != null,
            (x, y, z, distance) -> {
               GasSection section = grid.section(x, y, z);

               for (int s = section == null ? -1 : section.slot(x, y, z); s >= 0; s = section.next[s]) {
                  GasHit hit = new GasHit(new BlockPos(x, y, z), distance, gas(section, s));
                  if (condition.test(hit)) {
                     return hit;
                  }
               }

               return null;
            }
         )
      );
   }

   static List<GasStack> sum(GasGrid grid, BlockPos from, BlockPos to) {
      int minX = Math.min(from.getX(), to.getX());
      int minY = Math.min(from.getY(), to.getY());
      int minZ = Math.min(from.getZ(), to.getZ());
      int maxX = Math.max(from.getX(), to.getX());
      int maxY = Math.max(from.getY(), to.getY());
      int maxZ = Math.max(from.getZ(), to.getZ());
      Map<Integer, long[]> totals = new TreeMap<>();

      for (int sx = minX >> 4; sx <= maxX >> 4; sx++) {
         for (int sz = minZ >> 4; sz <= maxZ >> 4; sz++) {
            for (int sy = minY >> 4; sy <= maxY >> 4; sy++) {
               GasSection section = grid.peek(sx, sy, sz);
               for (int i = 0; section != null && i < section.count; i++) {
                  int cell = section.index[i] & '\uffff';
                  int x = sx << 4 | cell & 15;
                  int y = sy << 4 | cell >> 8 & 15;
                  int z = sz << 4 | cell >> 4 & 15;
                  long amount = section.amount[i] + section.pending[i];
                  if (amount > 0L && x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ) {
                     long[] total = totals.computeIfAbsent(Integer.valueOf(section.gas[i]), key -> new long[2]);
                     total[0] += amount;
                     total[1] += amount * section.heat[i];
                  }
               }
            }
         }
      }

      List<GasStack> gases = new ArrayList<>(totals.size());
      totals.forEach(
         (id, totalx) -> gases.add(new GasStack(GasTable.behavior(id), (int)Math.min(2147483647L, totalx[0]), 20 + (int)(totalx[1] / totalx[0])))
      );
      return gases;
   }

   private static GasReading.Gas gas(GasSection section, int s) {
      int id = section.gas[s];
      return new GasReading.Gas(id, GasTable.name(id), GasTable.behavior(id), (float)section.amount[s] / GasProperties.maxAmount(), 20 + section.heat[s]);
   }
}
