package com.wf.wflib.gas.world;

import com.wf.wflib.platform.world.Levels;
import com.wf.wflib.gas.api.GasSource;
import com.wf.wflib.gas.api.VolatileApi;
import com.wf.wflib.gas.sim.GasGrid;
import com.wf.wflib.gas.sim.GasTable;
import com.wf.wflib.gas.sim.GasSection;
import com.wf.wflib.gas.sim.GasWorld;
import com.wf.wflib.gas.rules.GasProperties;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

public final class GasSources {
   private static final GasSource[] NONE = new GasSource[0];
   private static final Map<GasSource.Kind, Map<BlockState, GasSource[]>> KNOWN = new EnumMap<>(GasSource.Kind.class);
   private static final Predicate<BlockState> IS_SCANNED = state -> state.is(BlockTags.FIRE)
      || of(GasSource.Kind.BLOCK, state).length > 0
      || !state.hasBlockEntity() && burners(state).length > 0;
   private static final Predicate<BlockState> IS_SAMPLED = state -> of(GasSource.Kind.FLUID, state).length > 0;
   private static final int EMISSION_STEPS = 10;
   private static final int MIN_PULSE = 30;
   private int period = 1;
   public static final int CAP_REACH = 16;
   public static final int MAX_RISE = 32;
   private static final Direction[] OUTLETS = new Direction[]{Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
   private static final int UP = Direction.UP.ordinal();
   private static final int DOWN = Direction.DOWN.ordinal();
   private final GasStore store;
   private final ServerLevel level;
   private final LongOpenHashSet visited = new LongOpenHashSet();
   private final GasSurfaces surfaces;
   private final boolean skyDimension;

   GasSources(GasStore store, ServerLevel level) {
      this.store = store;
      this.level = level;
      this.skyDimension = level.dimensionType().hasSkyLight();
      this.surfaces = new GasSurfaces(store, level);
   }

   void tick() {
      if (GasProperties.emissionEnabled()) {
         this.period = Math.max(1, GasProperties.emissionInterval() / 10);
         int bucket = (int)Math.floorMod((long)Levels.time(this.level), (long)this.period);
         this.visited.clear();
         int radius = this.level.getServer().getPlayerList().getSimulationDistance();

         for (ServerPlayer player : this.level.players()) {
            ChunkPos center = player.chunkPosition();

            for (int dx = -radius; dx <= radius; dx++) {
               for (int dz = -radius; dz <= radius; dz++) {
                  this.visit(center.x + dx, center.z + dz, bucket);
               }
            }
         }

         LongIterator var8 = this.level.getForcedChunks().iterator();

         while (var8.hasNext()) {
            long forced = (Long)var8.next();
            this.visit(ChunkPos.getX(forced), ChunkPos.getZ(forced), bucket);
         }

         this.tickSurfaces(bucket, Math.min(radius, 7));
      }
   }

   private void tickSurfaces(int bucket, int radius) {
      this.surfaces.startTick(this.skyDimension);
      if (!this.surfaces.isIdle()) {
         this.visited.clear();

         for (ServerPlayer player : this.level.players()) {
            ChunkPos center = player.chunkPosition();

            for (int dx = -radius; dx <= radius; dx++) {
               for (int dz = -radius; dz <= radius; dz++) {
                  LevelChunk chunk = this.due(center.x + dx, center.z + dz, bucket);
                  if (chunk != null) {
                     this.surfaces.visit(chunk, this.period);
                  }
               }
            }
         }
      }
   }

   private void visit(int cx, int cz, int bucket) {
      LevelChunk chunk = this.due(cx, cz, bucket);
      if (chunk != null) {
         this.sampleBurners(chunk);
         this.sampleSections(chunk);
      }
   }

   private LevelChunk due(int cx, int cz, int bucket) {
      return Math.floorMod(cx * 31 + cz, this.period) == bucket
            && this.visited.add(Levels.chunkKey(cx, cz))
            && this.level.shouldTickBlocksAt(Levels.chunkKey(cx, cz))
         ? this.level.getChunkSource().getChunkNow(cx, cz)
         : null;
   }

   public static long nearbyGas(GasGrid grid, int cx, int cz, int y) {
      GasGrid.Column column = (GasGrid.Column)grid.columns.get(GasGrid.columnKey(cx, cz));
      if (column == null) {
         return 0L;
      }

      long total = 0L;

      for (int sy = y - 16 >> 4; sy <= y + 16 >> 4; sy++) {
         GasSection section = (GasSection)column.sections.get(sy);
         if (section != null) {
            for (int i = 0; i < section.count; i++) {
               int cellY = sy << 4 | section.index[i] >> 8 & 15;
               if (Math.abs(cellY - y) <= 16 && !GasTable.evaporates(section.gas[i])) {
                  total += section.amount[i] + section.pending[i];
               }
            }
         }
      }

      return total;
   }

   private void sampleBurners(LevelChunk chunk) {
      for (BlockEntity entity : chunk.getBlockEntities().values()) {
         BlockPos pos = entity.getBlockPos();
         this.emitAround(pos.getX(), pos.getY(), pos.getZ(), burners(entity.getBlockState()));
      }
   }

   private void emitAround(int x, int y, int z, GasSource[] sources) {
      for (GasSource source : sources) {
         for (Direction outlet : OUTLETS) {
            if (this.emit(x + outlet.getStepX(), y + outlet.getStepY(), z + outlet.getStepZ(), outlet.getOpposite().ordinal(), source)) {
               break;
            }
         }
      }
   }

   private void sampleSections(LevelChunk chunk) {
      RandomSource random = this.level.random;
      ChunkPos pos = chunk.getPos();
      LevelChunkSection[] sections = chunk.getSections();

      for (int i = 0; i < sections.length; i++) {
         LevelChunkSection section = sections[i];
         if (!section.hasOnlyAir()) {
            int baseY = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i));
            if (section.maybeHas(IS_SCANNED)) {
               this.scan(section, pos, baseY);
            }

            if (section.maybeHas(IS_SAMPLED)) {
               for (int s = 0; s < GasProperties.emissionSamples(); s++) {
                  int fx = random.nextInt(16);
                  int fy = random.nextInt(16);
                  int fz = random.nextInt(16);

                  for (GasSource source : of(GasSource.Kind.FLUID, section.getBlockState(fx, fy, fz))) {
                     this.emit(pos.getMinBlockX() + fx, baseY + fy + 1, pos.getMinBlockZ() + fz, DOWN, source);
                  }
               }
            }
         }
      }
   }

   private void scan(LevelChunkSection section, ChunkPos pos, int baseY) {
      MutableBlockPos around = new MutableBlockPos();

      for (int fy = 0; fy < 16; fy++) {
         for (int fz = 0; fz < 16; fz++) {
            for (int fx = 0; fx < 16; fx++) {
               BlockState state = section.getBlockState(fx, fy, fz);
               if (!state.isAir()) {
                  int x = pos.getMinBlockX() + fx;
                  int y = baseY + fy;
                  int z = pos.getMinBlockZ() + fz;
                  if (state.is(BlockTags.FIRE)) {
                     for (GasSource source : this.fireSources(around, x, y, z)) {
                        this.emit(x, y, z, DOWN, source);
                     }
                  }

                  this.emitAround(x, y, z, of(GasSource.Kind.BLOCK, state));
                  if (!state.hasBlockEntity()) {
                     this.emitAround(x, y, z, burners(state));
                  }
               }
            }
         }
      }
   }

   public static void forgetKnown() {
      KNOWN.clear();
   }

   static GasSource[] of(GasSource.Kind kind, BlockState state) {
      return KNOWN.computeIfAbsent(kind, key -> new IdentityHashMap<>())
         .computeIfAbsent(
            state,
            key -> {
               if (kind == GasSource.Kind.FLUID && state.getFluidState().isEmpty()) {
                  return NONE;
               }

               GasSource[] sources = VolatileApi.sources()
                  .stream()
                  .filter(
                     source -> source.kind() == kind
                        && (kind == GasSource.Kind.FLUID ? source.from().has(state.getFluidState().getType()) : source.from().has(state))
                  )
                  .toArray(GasSource[]::new);
               return sources.length == 0 ? NONE : sources;
            }
         );
   }

   private static GasSource[] burners(BlockState state) {
      return state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT) ? of(GasSource.Kind.BURNER, state) : NONE;
   }

   private GasSource[] fireSources(MutableBlockPos around, int x, int y, int z) {
      for (Direction direction : Direction.values()) {
         GasSource[] sources = direction == Direction.UP
            ? NONE
            : of(GasSource.Kind.FIRE, this.level.getBlockState(around.set(x + direction.getStepX(), y + direction.getStepY(), z + direction.getStepZ())));
         if (sources.length > 0) {
            return sources;
         }
      }

      return NONE;
   }

   private boolean emit(int x, int y, int z, int side, GasSource known) {
      GasSource source = this.store.today(known);
      if (source != null && source.gasId() > 0 && (this.skyDimension || !source.onlyWithSky())) {
         float strength = this.store.strength(source.when(), x, y, z);
         return strength > 0.0F && this.emit(x, y, z, side, Math.round(source.volume() * strength), source.heat(), source.gasId());
      } else {
         return false;
      }
   }

   private boolean emit(int x, int y, int z, int side, int volume, int heat, int gasId) {
      int kind = this.store.kind(x, y, z);
      if (!GasWorld.opens(kind, side)) {
         return false;
      }

      int room = this.cellWithRoom(x, y, z);
      if (room < y && GasWorld.isDuct(kind)) {
         return false;
      }

      if (nearbyGas(this.store.grid, x >> 4, z >> 4, y) >= GasProperties.chunkGasCap()) {
         return true;
      }

      float share = (float)volume * this.period / GasProperties.emissionInterval();
      int pulse = Math.max(30, Math.round(share));
      if (this.level.random.nextFloat() >= share / pulse) {
         return true;
      }

      if (room >= y) {
         this.store.grid.give(x, room, z, gasId, Math.min(pulse, GasProperties.maxAmount() - this.store.grid.cellTotal(x, room, z)), heat);
      }

      return true;
   }

   private int cellWithRoom(int x, int y, int z) {
      for (int cellY = y; cellY < y + 32; cellY++) {
         int kind = this.store.kind(x, cellY, z);
         if (cellY > y && !GasWorld.opens(kind, DOWN)) {
            break;
         }

         if (this.store.grid.cellTotal(x, cellY, z) < GasProperties.maxAmount()) {
            return cellY;
         }

         if (!GasWorld.opens(kind, UP)) {
            break;
         }
      }

      return y - 1;
   }
}
