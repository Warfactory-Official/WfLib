package com.wf.wflib.gas.api;

final class CellSearch {
   private CellSearch() {
   }

   static <T> T nearest(int cx, int cy, int cz, int radius, CellSearch.Sections sections, CellSearch.Visitor<T> visitor) {
      if (!anySection(cx, cy, cz, radius, sections)) {
         return null;
      }

      for (int distance = 0; distance <= radius; distance++) {
         for (int dx = -distance; dx <= distance; dx++) {
            for (int dy = -distance; dy <= distance; dy++) {
               boolean face = Math.abs(dx) == distance || Math.abs(dy) == distance;
               int step = face ? 1 : 2 * distance;

               for (int dz = -distance; dz <= distance; dz += step) {
                  T found = visitor.visit(cx + dx, cy + dy, cz + dz, distance);
                  if (found != null) {
                     return found;
                  }
               }
            }
         }
      }

      return null;
   }

   private static boolean anySection(int cx, int cy, int cz, int radius, CellSearch.Sections sections) {
      for (int sx = cx - radius >> 4; sx <= cx + radius >> 4; sx++) {
         for (int sy = cy - radius >> 4; sy <= cy + radius >> 4; sy++) {
            for (int sz = cz - radius >> 4; sz <= cz + radius >> 4; sz++) {
               if (sections.hasGas(sx, sy, sz)) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   interface Sections {
      boolean hasGas(int var1, int var2, int var3);
   }

   interface Visitor<T> {
      T visit(int var1, int var2, int var3, int var4);
   }
}
