package com.wf.wflib.gas.world;

import com.wf.wflib.platform.world.Levels;
import com.wf.wflib.gas.api.GasSource;
import com.wf.wflib.gas.api.GasWhen;
import com.wf.wflib.gas.api.VolatileApi;
import com.wf.wflib.gas.sim.GasTable;
import com.wf.wflib.gas.rules.GasProperties;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap.Types;

final class GasSurfaces {
   static final int REACH = 7;
   private static final int COLUMNS = 256;
   private static final int SAMPLES = 8;
   private static final int WHOLE_CHUNKS_PER_TICK = 4;
   private static final int MIN_CELL = 70;
   private static final int UNSEEN_AFTER = 200;
   private static final int FORGET_PERIOD = 1200;
   private static final int BANK_SIZE = 24;
   private static final float BANK_EDGE = 0.25F;
   private final GasStore store;
   private final ServerLevel level;
   private final Long2LongOpenHashMap seen = new Long2LongOpenHashMap();
   private final Map<GasSource, GasSource> active = new HashMap<>();
   private long lastDayTime;
   private int wholeLeft;

   GasSurfaces(GasStore store, ServerLevel level) {
      this.store = store;
      this.level = level;
   }

   void startTick(boolean skyDimension) {
      long time = Levels.time(this.level);
      long dayTime = this.level.getDayTime();
      if (Math.abs(dayTime - this.lastDayTime) > 200L) {
         this.seen.clear();
      }

      this.lastDayTime = dayTime;
      if (time % 1200L == 0L) {
         this.seen.long2LongEntrySet().removeIf(entry -> time - entry.getLongValue() > 200L);
      }

      this.wholeLeft = 4;
      this.active.clear();

      for (GasSource source : VolatileApi.sources()) {
         GasSource today = source.kind() != GasSource.Kind.SURFACE || !skyDimension && source.onlyWithSky() ? null : this.store.today(source);
         if (today != null && today.gasId() > 0) {
            this.active.put(source, today);
         }
      }
   }

   boolean isIdle() {
      return this.active.isEmpty();
   }

   void visit(LevelChunk chunk, int period) {
      long key = Levels.chunkKey(chunk.getPos());
      long time = Levels.time(this.level);
      boolean whole = !this.seen.containsKey(key) || time - this.seen.get(key) > 200L;
      if (!whole || this.wholeLeft-- > 0) {
         this.seen.put(key, time);
         float share = 32.0F * period / GasProperties.emissionInterval();

         for (int i = 0; i < (whole ? 256 : 8); i++) {
            int column = whole ? i : this.level.random.nextInt(256);
            int fx = column & 15;
            int fz = column >> 4;
            int top = chunk.getHeight(Types.MOTION_BLOCKING, fx, fz);
            this.release(chunk, fx, top, fz, whole, share);
            int ground = chunk.getHeight(Types.MOTION_BLOCKING_NO_LEAVES, fx, fz);
            if (ground < top - 1) {
               this.release(chunk, fx, ground, fz, whole, share);
            }
         }
      }
   }

   private void release(LevelChunk chunk, int fx, int surface, int fz, boolean whole, float share) {
      if (surface >= Levels.minY(this.level)) {
         ChunkPos pos = chunk.getPos();
         int x = pos.getMinBlockX() + fx;
         int z = pos.getMinBlockZ() + fz;

         for (GasSource known : GasSources.of(GasSource.Kind.SURFACE, chunk.getBlockState(new BlockPos(x, surface, z)))) {
            GasSource source = this.active.get(known);
            if (source != null) {
               float strength = this.store.strength(source.when(), x, surface + 1, z);
               float bank = this.bank(source, x, z);
               if (!(strength * bank <= 0.0F)
                  && (
                     GasTable.evaporates(source.gasId())
                        || GasSources.nearbyGas(this.store.grid, pos.x, pos.z, surface) < GasProperties.chunkGasCap()
                  )) {
                  this.layer(
                     source,
                     x,
                     surface + 1,
                     z,
                     Math.min(1.0F, strength) * bank * source.height(),
                     whole ? Integer.MAX_VALUE : this.pulse(source.volume() * strength * share)
                  );
               }
            }
         }
      }
   }

   private int pulse(float volume) {
      int pulse = Math.max(70, Math.round(volume));
      return this.level.random.nextFloat() < volume / pulse ? pulse : 0;
   }

   private void layer(GasSource source, int x, int y, int z, float blocks, int left) {
      for (int up = 0; up < blocks && left > 0; up++) {
         if (this.store.kind(x, y + up, z) != 0) {
            return;
         }

         int target = Math.round(source.fill() * GasProperties.maxAmount() * Math.min(1.0F, blocks - up));
         int room = GasProperties.maxAmount() - this.store.grid.cellTotal(x, y + up, z);
         int volume = Math.min(Math.min(target - this.store.grid.amountOf(x, y + up, z, source.gasId()), room), left);
         if (target >= 70 && volume > 0) {
            this.store.grid.give(x, y + up, z, source.gasId(), volume, source.heat());
            left -= volume;
         }
      }
   }

   private float bank(GasSource source, int x, int z) {
      if (source.cover() >= 1.0F) {
         return 1.0F;
      }

      long seed = this.level.getSeed() ^ GasWhen.day(this.level.getDayTime()) * 31L;
      int cellX = Math.floorDiv(x, 24);
      int cellZ = Math.floorDiv(z, 24);
      float tx = smooth(Math.floorMod(x, 24) / 24.0F);
      float tz = smooth(Math.floorMod(z, 24) / 24.0F);
      float noise = Mth.lerp(
         tz,
         Mth.lerp(tx, corner(seed, cellX, cellZ, source), corner(seed, cellX + 1, cellZ, source)),
         Mth.lerp(tx, corner(seed, cellX, cellZ + 1, source), corner(seed, cellX + 1, cellZ + 1, source))
      );
      float spread = 0.5F + (noise - 0.5F) * 1.5F;
      return Mth.clamp((source.cover() - spread) / 0.25F, 0.0F, 1.0F);
   }

   private static float corner(long seed, int cellX, int cellZ, GasSource source) {
      return (float)GasWhen.random(seed, Levels.chunkKey(cellX, cellZ), source.gas());
   }

   private static float smooth(float t) {
      return t * t * (3.0F - 2.0F * t);
   }
}
