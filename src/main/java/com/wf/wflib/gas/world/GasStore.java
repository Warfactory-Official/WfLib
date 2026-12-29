package com.wf.wflib.gas.world;

import java.util.function.IntSupplier;


import com.wf.wflib.core.api.HitRouter;

import com.wf.wflib.platform.nbt.Nbt;
import com.wf.wflib.platform.world.Levels;
import net.minecraft.world.level.chunk.LevelChunkSection;
import it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import net.neoforged.neoforge.network.PacketDistributor;


import com.wf.wflib.gas.api.GasAir;
import com.wf.wflib.gas.api.GasDissipatedEvent;
import com.wf.wflib.gas.api.GasSource;
import com.wf.wflib.gas.api.GasStack;
import com.wf.wflib.gas.api.GasWhen;
import com.wf.wflib.gas.api.GasWind;
import com.wf.wflib.gas.api.VolatileApi;
import com.wf.wflib.gas.block.GasBlock;
import com.wf.wflib.gas.net.GasCellsPacket;
import com.wf.wflib.gas.content.EngineBlocks;
import com.wf.wflib.gas.content.EngineSounds;
import com.wf.wflib.gas.sim.GasGrid;
import com.wf.wflib.gas.sim.GasTable;
import com.wf.wflib.gas.sim.GasSection;
import com.wf.wflib.gas.sim.GasSim;
import com.wf.wflib.gas.sim.GasWorld;
import com.wf.wflib.gas.rules.GasFillable;
import com.wf.wflib.gas.rules.GasProperties;
import com.wf.wflib.gas.rules.IdList;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.Level.ExplosionInteraction;
import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.RedstoneTorchBlock;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class GasStore implements GasWorld {
   private static final Map<ServerLevel, GasStore> STORES = new ConcurrentHashMap<>();
   /** Writes from other threads; applied by the owner at the start of its step. */
   private final ConcurrentLinkedQueue<Consumer<GasStore>> inbox = new ConcurrentLinkedQueue<>();
   private static final String SAVE_KEY = "wflib_gas";
   private static final Float GAS_BLAST_RESISTANCE = 100.0F;
   private static final int WORLD_TOP_MARGIN = 8;
   public final ServerLevel level;
   public final GasGrid grid = new GasGrid();
   public final GasSim sim;
   private final GasSources sources;
   private final GasReactions reactions;
   private final MutableBlockPos cursor = new MutableBlockPos();
   private final List<GasGrid.Column> tickList = new ArrayList<>();
   private final LevelChunk[] found = new LevelChunk[64];
   private final long[] foundAt = new long[64];
   private boolean cycling;
   private final ExplosionDamageCalculator GAS_ABSORBS_BLAST = new ExplosionDamageCalculator() {
      public Optional<Float> getBlockExplosionResistance(Explosion explosion, BlockGetter getter, BlockPos pos, BlockState state, FluidState fluid) {
         return state.isAir() && GasStore.this.grid.gasAt(pos.getX(), pos.getY(), pos.getZ()) != 0
            ? Optional.of(GasStore.GAS_BLAST_RESISTANCE)
            : super.getBlockExplosionResistance(explosion, getter, pos, state, fluid);
      }
   };
   private static final int DECOMPRESSION_QUIET_TICKS = 200;
   private static final int DECOMPRESSION_QUIET_RADIUS = 32;
   private final List<long[]> recentDecompressions = new ArrayList<>();
   private static final int AIR_PERIOD = 100;
   private final Long2ObjectOpenHashMap<GasAir[]> air = new Long2ObjectOpenHashMap();
   private final MutableBlockPos airPos = new MutableBlockPos();
   private RainLog rain;
   private long airPeriod;
   private long airDayPeriod;
   private static final int WIND_PERIOD = 20;
   private final Long2ObjectOpenHashMap<Vec3> winds = new Long2ObjectOpenHashMap();
   private long windPeriod;
   private final LowGround lowGround = new LowGround(this::groundAt);
   public long tickNanos;
   private static final int LOSS_PERIOD = 20;
   private final Map<GasStore.LossKey, GasStore.Loss> losses = new HashMap<>();
   private static final double JET_MAX_SPEED = 0.6;
   private final Long2ObjectOpenHashMap<float[]> jets = new Long2ObjectOpenHashMap();
   private final Long2ObjectOpenHashMap<int[]> jetBounds = new Long2ObjectOpenHashMap();

   private GasStore(ServerLevel level) {
      this.level = level;
      this.grid.own(level.getServer().getRunningThread());
      if (HitRouter.hosted()) {
         this.grid.publish();
      }
      this.sim = new GasSim(this.grid, this, new Random());
      this.sources = new GasSources(this, level);
      this.reactions = new GasReactions(this, level);
   }

   public static GasStore of(ServerLevel level) {
      return STORES.computeIfAbsent(level, GasStore::new);
   }

   public void post(Consumer<GasStore> write) {
      this.inbox.add(write);
   }

   /**
    * Tops {@code cells} up to full with a gas that is gone after {@code duration} ticks.
    *
    * @param cells packed {@link BlockPos}
    */
   public void release(int gasId, long[] cells, int duration) {
      this.write(() -> {
         this.grid.tick = (int)Levels.time(this.level);
         this.grid.expiry = this.grid.tick + duration;
         for (long packed : cells) {
            int x = BlockPos.getX(packed);
            int y = BlockPos.getY(packed);
            int z = BlockPos.getZ(packed);
            int room = GasProperties.maxAmount() - this.grid.cellTotal(x, y, z);
            this.grid.give(x, y, z, gasId, Math.max(room, 1), 0);
         }

         this.grid.expiry = 0;
      });
   }

   /** Cell and gas (0 = room) claimed by other threads and not yet in the published state. */
   private final Map<Claim, Integer> claims = new ConcurrentHashMap<>();
   private final List<Runnable> settled = new ArrayList<>();

   private record Claim(long pos, int gas) {
   }

   /** Off the owner: {@code want} out of the cell, never more than is unclaimed. */
   public int takeLater(int x, int y, int z, int gasId, int want) {
      Claim claim = new Claim(BlockPos.asLong(x, y, z), gasId);
      int got = this.claim(claim, want, () -> this.grid.amountOf(x, y, z, gasId));
      if (got > 0) {
         this.post(store -> {
            store.grid.take(x, y, z, gasId, got);
            store.settle(claim, got);
         });
      }

      return got;
   }

   /** Off the owner: {@code want} into the cell, never past {@code capacity}. */
   public int giveLater(int x, int y, int z, int gasId, int want, int capacity, int heat) {
      Claim claim = new Claim(BlockPos.asLong(x, y, z), 0);
      int got = this.claim(claim, want, () -> capacity - this.grid.cellTotal(x, y, z));
      if (got > 0) {
         this.post(store -> {
            store.grid.give(x, y, z, gasId, got, heat);
            store.settle(claim, got);
         });
      }

      return got;
   }

   /** Claimed against the cell, not yet applied. {@code gasId} 0: claimed room. */
   public int claimed(int x, int y, int z, int gasId) {
      return this.claims.isEmpty() ? 0 : this.claims.getOrDefault(new Claim(BlockPos.asLong(x, y, z), gasId), 0);
   }

   /** {@code there} read under the claim's lock: a settled claim => its state is already published. */
   private int claim(Claim claim, int want, IntSupplier there) {
      int[] got = new int[1];
      this.claims.compute(claim, (key, held) -> {
         int used = held == null ? 0 : held;
         got[0] = Math.max(0, Math.min(want, there.getAsInt() - used));
         return used + got[0] == 0 ? null : used + got[0];
      });
      return got[0];
   }

   private void settle(Claim claim, int amount) {
      this.settled.add(() -> this.claims.computeIfPresent(claim, (key, held) -> held > amount ? held - amount : null));
   }

   /** Runs now on the owner, else at the next step. */
   public void write(Runnable write) {
      if (this.grid.owned()) {
         write.run();
      } else {
         this.post(store -> write.run());
      }
   }

   private void drain() {
      for (Consumer<GasStore> write = this.inbox.poll(); write != null; write = this.inbox.poll()) {
         write.accept(this);
      }
   }

   public void blockChanged(BlockPos pos) {
      if (this.grid.owned()) {
         this.applyBlockChange(pos);
      } else {
         BlockPos at = pos.immutable();
         this.post(store -> store.applyBlockChange(at));
      }
   }

   private void applyBlockChange(BlockPos pos) {
      LevelChunk chunk = this.chunkNow(pos.getX() >> 4, pos.getZ() >> 4);
      if (chunk != null) {
         BlockState state = chunk.getBlockState(pos);
         if (!state.isAir()
            && !(state.getBlock() instanceof GasBlock)
            && !GasFillable.isFillable(chunk, pos, state)
            && this.grid.gasAt(pos.getX(), pos.getY(), pos.getZ()) != 0) {
            this.sim.displaceAt(pos.getX(), pos.getY(), pos.getZ());
         }
      }

      this.grid.wakeAround(pos.getX(), pos.getY(), pos.getZ());
   }

   /** Densest gas at a cell. */
   public int gasAt(BlockPos pos) {
      return this.grid.gasAt(pos.getX(), pos.getY(), pos.getZ());
   }

   public static void forgetRules() {
      GasSources.forgetKnown();
      GasReactions.forgetKnown();
      GasDucts.forgetKnown();
   }

   public static void forgetAll() {
      STORES.clear();
   }

   private LevelChunk chunkNow(int cx, int cz) {
      if (!this.cycling || !this.grid.owned()) {
         return this.level.getChunkSource().getChunkNow(cx, cz);
      }

      int slot = cx & 7 | (cz & 7) << 3;
      long key = Levels.chunkKey(cx, cz);
      LevelChunk chunk = this.found[slot];
      if (chunk == null || this.foundAt[slot] != key) {
         chunk = this.level.getChunkSource().getChunkNow(cx, cz);
         this.found[slot] = chunk;
         this.foundAt[slot] = key;
      }

      return chunk;
   }

   @Override
   public int kind(int x, int y, int z) {
      if (y >= Levels.minY(this.level) && y < Levels.maxYExclusive(this.level)) {
         LevelChunk chunk = this.chunkNow(x >> 4, z >> 4);
         if (chunk == null) {
            return 2;
         }

         BlockPos.MutableBlockPos at = this.grid.owned() ? this.cursor : new BlockPos.MutableBlockPos();
         BlockState state = chunk.getBlockState(at.set(x, y, z));
         if (!state.isAir() && !(state.getBlock() instanceof GasBlock)) {
            int duct = GasDucts.kind(state);
            if (duct != -1) {
               return duct;
            } else {
               return GasFillable.isFillable(chunk, at, state) ? 0 : 2;
            }
         } else {
            return 0;
         }
      } else {
         return 2;
      }
   }

   /** Section -> palette holds an ignition source; valid for one cycle. */
   private final Long2BooleanOpenHashMap ignitable = new Long2BooleanOpenHashMap();

   /** Per section of the box: a palette test, then block reads only where it can match. */
   @Override
   public boolean ignitionNear(int x, int y, int z, int range) {
      int lowY = Math.max(y - range, Levels.minY(this.level));
      int highY = Math.min(y + range, Levels.maxYExclusive(this.level) - 1);
      for (int sx = x - range >> 4; sx <= x + range >> 4; sx++) {
         for (int sz = z - range >> 4; sz <= z + range >> 4; sz++) {
            LevelChunk chunk = this.chunkNow(sx, sz);
            if (chunk == null) {
               continue;
            }

            for (int sy = lowY >> 4; sy <= highY >> 4; sy++) {
               LevelChunkSection section = chunk.getSection(chunk.getSectionIndexFromSectionY(sy));
               if (this.mayIgnite(section, sx, sy, sz) && ignitionIn(section,
                     Math.max(x - range, sx << 4), Math.max(lowY, sy << 4), Math.max(z - range, sz << 4),
                     Math.min(x + range, (sx << 4) + 15), Math.min(highY, (sy << 4) + 15),
                     Math.min(z + range, (sz << 4) + 15))) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   private boolean mayIgnite(LevelChunkSection section, int sx, int sy, int sz) {
      if (section.hasOnlyAir()) {
         return false;
      }

      if (!this.cycling) {
         return section.maybeHas(GasStore::isIgnitionSource);
      }

      long key = SectionPos.asLong(sx, sy, sz);
      if (this.ignitable.containsKey(key)) {
         return this.ignitable.get(key);
      }

      boolean may = section.maybeHas(GasStore::isIgnitionSource);
      this.ignitable.put(key, may);
      return may;
   }

   private static boolean ignitionIn(LevelChunkSection section, int x0, int y0, int z0, int x1, int y1, int z1) {
      for (int x = x0; x <= x1; x++) {
         for (int y = y0; y <= y1; y++) {
            for (int z = z0; z <= z1; z++) {
               if (isIgnitionSource(section.getBlockState(x & 15, y & 15, z & 15))) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   private static boolean isIgnitionSource(BlockState state) {
      if (!state.is((Block)EngineBlocks.GAS_FLAME.get())
         && !state.is(Blocks.FIRE)
         && !state.is(Blocks.SOUL_FIRE)
         && !state.is(Blocks.LAVA)
         && !state.is(Blocks.TORCH)
         && !state.is(Blocks.WALL_TORCH)
         && !state.is(Blocks.SOUL_TORCH)
         && !state.is(Blocks.SOUL_WALL_TORCH)) {
         boolean litType = state.is(Blocks.CAMPFIRE)
            || state.is(Blocks.SOUL_CAMPFIRE)
            || state.is(Blocks.FURNACE)
            || state.is(Blocks.BLAST_FURNACE)
            || state.is(Blocks.SMOKER);
         return litType && state.hasProperty(BlockStateProperties.LIT) && (Boolean)state.getValue(BlockStateProperties.LIT);
      } else {
         return true;
      }
   }

   @Override
   public void explode(int x, int y, int z, float power) {
      this.level
         .playSound(null, x + 0.5, y + 0.5, z + 0.5, (SoundEvent)EngineSounds.EXPLOSION.get(), SoundSource.BLOCKS, Math.min(1.0F, 0.5F + power / 16.0F), 1.0F);
      HitRouter.lease(this.level, new BlockPos(x, y, z), () -> this.level
         .explode(null, null, this.GAS_ABSORBS_BLAST, x + 0.5, y + 0.5, z + 0.5, power, true, ExplosionInteraction.TNT));
   }

   @Override
   public void smother(int x, int y, int z) {
      HitRouter.lease(this.level, new BlockPos(x, y, z), () -> this.smotherNow(x, y, z));
   }

   private void smotherNow(int x, int y, int z) {
      LevelChunk chunk = this.chunkNow(x >> 4, z >> 4);
      if (chunk != null) {
         this.cursor.set(x, y, z);
         BlockState state = chunk.getBlockState(this.cursor);
         if (!state.isAir()) {
            if (state.getBlock() instanceof TorchBlock && !(state.getBlock() instanceof RedstoneTorchBlock)) {
               this.level.destroyBlock(this.cursor.immutable(), true);
            } else if (state.is(BlockTags.FIRE) || state.is((Block)EngineBlocks.GAS_FLAME.get())) {
               this.level.removeBlock(this.cursor, false);
               this.level.levelEvent(1009, this.cursor, 0);
            } else if ((state.getBlock() instanceof CampfireBlock || state.getBlock() instanceof AbstractCandleBlock)
               && state.hasProperty(BlockStateProperties.LIT)
               && (Boolean)state.getValue(BlockStateProperties.LIT)) {
               this.level.setBlock(this.cursor, (BlockState)state.setValue(BlockStateProperties.LIT, false), 3);
               this.level.levelEvent(1009, this.cursor, 0);
            }
         }
      }
   }

   @Override
   public void gasLeak(int x, int y, int z, int kind, float strength) {
      if (kind == 3) {
         long now = Levels.time(this.level);
         this.recentDecompressions.removeIf(entryx -> now - entryx[3] > 200L);

         for (long[] entry : this.recentDecompressions) {
            long dx = entry[0] - x;
            long dy = entry[1] - y;
            long dz = entry[2] - z;
            if (dx * dx + dy * dy + dz * dz <= 1024L) {
               kind = 1;
               break;
            }
         }

         if (kind == 3) {
            this.recentDecompressions.add(new long[]{x, y, z, now});
         }
      }

      DeferredHolder<SoundEvent, SoundEvent> sound = kind == 0
         ? EngineSounds.LEAK_BREEZE
         : (kind == 1 ? EngineSounds.LEAK_WIND : (kind == 2 ? EngineSounds.LEAK_HISS : EngineSounds.LEAK_DECOMPRESSION));
      float volume = (kind == 0 ? 0.25F : (kind == 3 ? 1.0F : 0.6F)) * (0.7F + 0.3F * strength);
      this.level.playSound(null, x + 0.5, y + 0.5, z + 0.5, (SoundEvent)sound.get(), SoundSource.AMBIENT, volume, 0.8F + 0.3F * strength);
   }

   @Override
   public boolean nearWorldTop(int y) {
      return y >= Levels.maxYExclusive(this.level) - 8;
   }

   @Override
   public boolean openToSky(int x, int y, int z) {
      LevelChunk chunk = this.chunkNow(x >> 4, z >> 4);
      return chunk != null && y >= chunk.getHeight(Types.MOTION_BLOCKING, x & 15, z & 15);
   }

   private GasAir airOf(int x, int y, int z) {
      long period = Levels.time(this.level) / 100L;
      long dayPeriod = this.level.getDayTime() / 100L;
      if (period != this.airPeriod || dayPeriod != this.airDayPeriod) {
         this.air.clear();
         this.airPeriod = period;
         this.airDayPeriod = dayPeriod;
      }

      long key = SectionPos.asLong(x >> 4, y >> 4, z >> 4);
      GasAir[] byLight = (GasAir[])this.air.computeIfAbsent(key, k -> new GasAir[16]);
      int light = this.level.getBrightness(LightLayer.SKY, this.airPos.set(x, y, z));
      if (byLight[light] == null) {
         byLight[light] = VolatileApi.climate().at(this.level, new BlockPos(x & -16 | 8, y & -16 | 8, z & -16 | 8), light / 15.0F);
      }

      return byLight[light];
   }

   @Override
   public float airCelsius(int x, int y, int z) {
      return this.airOf(x, y, z).celsius();
   }

   @Override
   public float airCooledBy(int x, int y, int z) {
      return this.airOf(x, y, z).cooledBy();
   }

   public Vec3 windOf(int x, int y, int z) {
      GasWind wind = VolatileApi.wind();
      if (wind != null && !(GasProperties.windStrength() <= 0.0F)) {
         if (!this.grid.owned()) {
            return wind.at(this.level, new BlockPos(x & -16 | 8, y & -16 | 8, z & -16 | 8))
               .multiply(GasProperties.windStrength(), 0.0, GasProperties.windStrength());
         }

         long period = Levels.time(this.level) / 20L;
         if (period != this.windPeriod) {
            this.winds.clear();
            this.windPeriod = period;
         }

         long key = SectionPos.asLong(x >> 4, y >> 4, z >> 4);
         Vec3 here = (Vec3)this.winds.get(key);
         if (here == null) {
            here = wind.at(this.level, new BlockPos(x & -16 | 8, y & -16 | 8, z & -16 | 8))
               .multiply(GasProperties.windStrength(), 0.0, GasProperties.windStrength());
            this.winds.put(key, here);
         }

         return here;
      } else {
         return Vec3.ZERO;
      }
   }

   @Override
   public float windX(int x, int y, int z) {
      return (float)this.windOf(x, y, z).x;
   }

   @Override
   public float windZ(int x, int y, int z) {
      return (float)this.windOf(x, y, z).z;
   }

   @Override
   public boolean simulates(int cx, int cz) {
      return this.level.shouldTickBlocksAt(Levels.chunkKey(cx, cz));
   }

   private RainLog rain() {
      this.rain = this.rain == null ? RainLog.of(this.level) : this.rain;
      return this.rain;
   }

   GasSource today(GasSource source) {
      return source.today(this.level.getSeed(), this.level.getDayTime(), this.rain().before(this.level.getDayTime()));
   }

   private int groundAt(int x, int z) {
      LevelChunk chunk = this.chunkNow(x >> 4, z >> 4);
      return chunk == null ? Integer.MAX_VALUE : chunk.getHeight(Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15);
   }

   float strength(GasWhen when, int x, int y, int z) {
      if (when.isHeight(y)
         && (!when.needsOpenSky() || this.openToSky(x, y, z))
         && (when.biomes() == IdList.ANY || when.biomes().has(this.level.getBiome(this.airPos.set(x, y, z)), Registries.BIOME))) {
         float calm = when.readsGround() ? when.lowness(this.lowGround.rise(x, y - 1, z, when.valleyRadius(), Levels.time(this.level))) : 1.0F;
         if (calm > 0.0F && when.readsWind() && VolatileApi.wind() != null && this.openToSky(x, y, z)) {
            calm *= when.calm((float)this.windOf(x, y, z).horizontalDistance());
         }

         return calm <= 0.0F ? 0.0F : calm * (when.readsAir() ? when.strength(this.airCelsius(x, y, z), this.airCooledBy(x, y, z)) : 1.0F);
      } else {
         return 0.0F;
      }
   }

   @Override
   public void placeFire(int x, int y, int z) {
      BlockPos at = new BlockPos(x, y, z);
      HitRouter.lease(this.level, at, () -> {
         this.ignitable.clear();
         this.level.setBlock(at, ((Block)EngineBlocks.GAS_FLAME.get()).defaultBlockState(), 3);
      });
   }

   @Override
   public void removeFire(int x, int y, int z) {
      BlockPos at = new BlockPos(x, y, z);
      HitRouter.lease(this.level, at, () -> {
         BlockState state = this.level.getBlockState(at);
         if (state.is((Block)EngineBlocks.GAS_FLAME.get()) || state.is(Blocks.FIRE)) {
            this.level.removeBlock(at, false);
         }
      });
   }

   @Override
   public void smoke(int x, int y, int z) {
      this.level.sendParticles(ParticleTypes.SMOKE, x + 0.5, y + 1.1, z + 0.5, 2, 0.25, 0.1, 0.25, 0.01);
   }

   @Override
   public void gasParticles(int x, int y, int z, int count) {
      this.level.sendParticles(ParticleTypes.SMOKE, x + 0.5, y + 0.5, z + 0.5, count, 0.25, 0.25, 0.25, 0.005);
   }

   public void tick() {
      long start = System.nanoTime();
      this.drain();
      this.cycling = true;
      this.cycle();
      this.cycling = false;
      if (HitRouter.hosted()) {
         this.grid.publish();
      }

      this.settled.forEach(Runnable::run);
      this.settled.clear();
      Arrays.fill(this.found, null);
      this.ignitable.clear();
      this.tickNanos = System.nanoTime() - start;
   }

   private boolean runs(GasGrid.Column column) {
      return !column.unloading && this.simulates(column.cx, column.cz) && this.chunkNow(column.cx, column.cz) != null;
   }

   private void cycle() {
      long time = Levels.time(this.level);
      this.grid.tick = (int)time;
      if (time % 20L == 0L && this.level.isRaining()) {
         this.rain().rained(this.level.getDayTime());
      }

      int interval = GasProperties.tickInterval();
      if (time % interval == 0L && VolatileApi.wind() != null) {
         this.tickList.clear();
         ObjectIterator var4 = this.grid.columns.values().iterator();

         while (var4.hasNext()) {
            GasGrid.Column column = (GasGrid.Column)var4.next();
            if (this.runs(column)) {
               this.tickList.add(column);
            }
         }

         this.sim.blow(this.tickList);
      }

      this.tickList.clear();
      this.tickList.addAll(this.grid.columns.values());

      for (GasGrid.Column column : this.tickList) {
         int phase = Math.floorMod(column.cx * 31 + column.cz, interval);
         long shifted = time + phase;
         if (shifted % interval == 0L && this.runs(column)) {
            this.sim.tickColumn(column, shifted / interval);
         }
      }

      for (GasGrid.Column column : this.tickList) {
         if (column.pressureActive && this.runs(column)) {
            this.sim.tickPressure(column);
         }
      }

      this.applyJets();
      this.sources.tick();
      this.reactions.tick(this.tickList);
      if (time % 20L == 0L) {
         this.reportLosses();
      }

      this.flush();
   }

   @Override
   public void dissipated(int x, int y, int z, int gasId, int volume, int cause) {
      if (volume > 0) {
         GasStore.Loss loss = this.losses.computeIfAbsent(new GasStore.LossKey(x >> 4, z >> 4, gasId, cause), key -> new GasStore.Loss());
         loss.volume += volume;
         loss.x += (long)x * volume;
         loss.y += (long)y * volume;
         loss.z += (long)z * volume;
      }
   }

   private void reportLosses() {
      if (!this.losses.isEmpty()) {
         Map<GasStore.LossKey, GasStore.Loss> reported = new HashMap<>(this.losses);
         this.losses.clear();
         reported.forEach(
            (key, loss) -> {
               BlockPos pos = new BlockPos(
                  (int)Math.floorDiv(loss.x, loss.volume), (int)Math.floorDiv(loss.y, loss.volume), (int)Math.floorDiv(loss.z, loss.volume)
               );
               NeoForge.EVENT_BUS
                  .post(
                     new GasDissipatedEvent(
                        this.level,
                        pos,
                        GasStack.of(GasTable.behavior(key.gasId()), (int)Math.min(2147483647L, loss.volume)),
                        GasDissipatedEvent.Cause.values()[key.cause()]
                     )
                  );
            }
         );
      }
   }

   @Override
   public void gasJet(int x, int y, int z, int dx, int dy, int dz, float strength) {
      float[] flow = (float[])this.jets.computeIfAbsent(BlockPos.asLong(x, y, z), key -> new float[3]);
      flow[0] += dx * strength;
      flow[1] += dy * strength;
      flow[2] += dz * strength;
      int[] box = (int[])this.jetBounds.computeIfAbsent(GasGrid.columnKey(x >> 4, z >> 4), key -> new int[]{x, y, z, x, y, z});
      box[0] = Math.min(box[0], x);
      box[1] = Math.min(box[1], y);
      box[2] = Math.min(box[2], z);
      box[3] = Math.max(box[3], x);
      box[4] = Math.max(box[4], y);
      box[5] = Math.max(box[5], z);
   }

   private void applyJets() {
      if (!this.jets.isEmpty()) {
         ObjectIterator var1 = this.jetBounds.values().iterator();

         while (var1.hasNext()) {
            int[] box = (int[])var1.next();
            AABB area = new AABB(box[0], box[1], box[2], box[3] + 1, box[4] + 1, box[5] + 1).inflate(1.0);

            for (Entity entity : this.level
               .getEntities((Entity)null, area, entityx -> !entityx.isSpectator() && !(entityx instanceof Player player && player.getAbilities().flying))) {
               float[] feet = (float[])this.jets.get(entity.blockPosition().asLong());
               float[] eyes = (float[])this.jets.get(BlockPos.containing(entity.getEyePosition()).asLong());
               double fx = (feet == null ? 0.0F : feet[0]) + (eyes == null ? 0.0F : eyes[0]);
               double fy = (feet == null ? 0.0F : feet[1]) + (eyes == null ? 0.0F : eyes[1]);
               double fz = (feet == null ? 0.0F : feet[2]) + (eyes == null ? 0.0F : eyes[2]);
               double strength = Math.sqrt(fx * fx + fy * fy + fz * fz);
               if (!(strength < 0.001)) {
                  double speed = 0.6 * Math.min(2.0, strength);
                  Vec3 direction = Levels.vec(fx / strength, fy / strength, fz / strength);
                  Vec3 motion = entity.getDeltaMovement();
                  double missing = speed - motion.dot(direction);
                  if (missing > 0.0) {
                     Vec3 push = direction.scale(missing);
                     HitRouter.apply(this.level, entity, () -> {
                        entity.setDeltaMovement(entity.getDeltaMovement().add(push));
                        entity.hurtMarked = true;
                        entity.fallDistance = 0.0F;
                     });
                  }
               }
            }
         }

         this.jets.clear();
         this.jetBounds.clear();
      }
   }

   private void flush() {
      for (GasSection section : this.grid.dirtySections) {
         section.queued = false;
         LevelChunk chunk = this.level.getChunkSource().getChunkNow(section.sx, section.sz);
         if (chunk == null) {
            section.dirty.clear();
         } else {
            GasCellsPacket packet = GasCellsPacket.ofDirty(section);
            PacketDistributor.sendToPlayersTrackingChunk(this.level, chunk.getPos(), packet);
         }
      }

      this.grid.dirtySections.clear();

      for (GasGrid.Column column : this.tickList) {
         if (column.changed) {
            column.changed = false;
            LevelChunk chunk = this.level.getChunkSource().getChunkNow(column.cx, column.cz);
            if (chunk != null) {
               chunk.setUnsaved(true);
            }
         }
      }
   }

   public List<String> describeChunk(int x, int y, int z) {
      int cx = x >> 4;
      int cz = z >> 4;
      List<String> lines = new ArrayList<>();
      GasGrid.Column column = (GasGrid.Column)this.grid.columns.get(GasGrid.columnKey(cx, cz));
      long total = 0L;
      TreeMap<Integer, TreeMap<String, Long>> bySection = new TreeMap<>(Comparator.reverseOrder());
      int hottest = 0;
      if (column != null) {
         ObjectIterator here = column.sections.values().iterator();

         while (here.hasNext()) {
            GasSection section = (GasSection)here.next();

            for (int i = 0; i < section.count; i++) {
               long volume = section.amount[i] + section.pending[i];
               total += volume;
               hottest = Math.max(hottest, section.heat[i]);
               bySection.computeIfAbsent(section.sy, key -> new TreeMap<>()).merge(GasTable.name(section.gas[i]), volume, Long::sum);
            }
         }
      }

      lines.add("chunk " + cx + "," + cz + ": total = " + total + ", hottest = " + hottest + " degrees above the air");
      bySection.forEach((sy, gases) -> lines.add("  y " + (sy << 4) + " to " + ((sy << 4) + 15) + ": " + gases));
      lines.add(String.format(Locale.ROOT, "air here: %.1f C, %.1f below the daily average", this.airCelsius(x, y, z), this.airCooledBy(x, y, z)));
      BlockPos here = new BlockPos(x, y, z);
      lines.add(
         String.format(
            Locale.ROOT,
            "temperature here: %.1f C, players feel %.1f from gas",
            VolatileApi.celsiusAt(this.level, here),
            VolatileApi.gasHeatAt(this.level, here)
         )
      );
      lines.add(
         String.format(
            Locale.ROOT,
            "today: %.1f C from the usual, nights cool down %.1f C, rain before sunset: %s",
            -DayClimate.dayVariation() * DayClimate.cold(this.level.getSeed(), this.level.getDayTime()),
            DayClimate.swing(DayClimate.cold(this.level.getSeed(), this.level.getDayTime())),
            this.rain().before(this.level.getDayTime()) ? "yes" : "no"
         )
      );
      Vec3 wind = this.windOf(x, y, z);
      lines.add(
         String.format(
            Locale.ROOT,
            "wind here: %.1f blocks per second (x %.1f, z %.1f), %s",
            wind.horizontalDistance(),
            wind.x,
            wind.z,
            VolatileApi.wind() == null ? "no wind mod" : (this.openToSky(x, y, z) ? "open sky" : "sheltered")
         )
      );
      lines.add(String.format(Locale.ROOT, "gas in this dimension took %.2f ms in the last tick", this.tickNanos / 1000000.0));

      for (GasSource source : VolatileApi.sources()) {
         GasSource today = source.kind() == GasSource.Kind.SURFACE ? this.today(source) : null;
         if (today != null) {
            lines.add("tonight: " + today.gas() + ", " + today.height() + " blocks high");
         }
      }

      lines.add("near y " + y + ": " + GasSources.nearbyGas(this.grid, cx, cz, y) + " / cap " + GasProperties.chunkGasCap());
      return lines;
   }

   public void save(ChunkPos pos, CompoundTag chunkTag) {
      GasGrid.Column column = (GasGrid.Column)this.grid.columns.get(GasGrid.columnKey(pos.x, pos.z));
      if (column != null && !column.sections.isEmpty()) {
         ListTag sections = new ListTag();
         ObjectIterator var5 = column.sections.values().iterator();

         while (var5.hasNext()) {
            GasSection section = (GasSection)var5.next();
            ListTag palette = new ListTag();
            List<Short> paletteIds = new ArrayList<>();
            int[] data = new int[section.count * 3];
            int[] left = new int[section.count];

            for (int i = 0; i < section.count; i++) {
               int paletteIndex = paletteIds.indexOf(section.gas[i]);
               if (paletteIndex < 0) {
                  paletteIndex = paletteIds.size();
                  paletteIds.add(section.gas[i]);
                  palette.add(StringTag.valueOf(GasTable.name(section.gas[i])));
               }

               data[i * 3] = section.index[i] & '\uffff' | paletteIndex << 16;
               left[i] = section.expires[i] == 0 ? 0 : Math.max(1, section.expires[i] - this.grid.tick);
               data[i * 3 + 1] = section.amount[i] + section.pending[i];
               data[i * 3 + 2] = section.flags[i] & 255 | section.heat[i] << 8;
            }

            CompoundTag tag = new CompoundTag();
            tag.putInt("Y", section.sy);
            tag.put("Palette", palette);
            Nbt.putIntArray(tag, "Cells", data);
            Nbt.putIntArray(tag, "Left", left);
            sections.add(tag);
         }

         chunkTag.put("wflib_gas", sections);
      }

      if (column != null && column.unloading) {
         this.grid.columns.remove(GasGrid.columnKey(pos.x, pos.z));
      }
   }

   public void load(ChunkPos pos, CompoundTag chunkTag) {
      if (Nbt.contains(chunkTag, "wflib_gas", 9)) {
         ListTag sections = Nbt.getList(chunkTag, "wflib_gas", 10);

         for (int s = 0; s < sections.size(); s++) {
            CompoundTag tag = Nbt.getCompound(sections, s);
            int sy = Nbt.getInt(tag, "Y");
            ListTag palette = Nbt.getList(tag, "Palette", 8);
            int[] data = Nbt.getIntArray(tag, "Cells");
            int[] left = Nbt.getIntArray(tag, "Left");
            int[] ids = new int[palette.size()];

            for (int i = 0; i < ids.length; i++) {
               ids[i] = GasTable.id(Nbt.getString(palette, i));
            }

            for (int i = 0; i + 2 < data.length; i += 3) {
               int gasId = ids[data[i] >>> 16];
               if (gasId != 0 && data[i + 1] > 0) {
                  int cell = data[i] & 65535;
                  int x = pos.x << 4 | cell & 15;
                  int z = pos.z << 4 | cell >> 4 & 15;
                  int y = sy << 4 | cell >> 8 & 15;
                  this.grid.expiry = i / 3 >= left.length || left[i / 3] == 0 ? 0 : (int)Levels.time(this.level) + left[i / 3];
                  boolean added = this.grid.add(x, y, z, gasId, data[i + 1]);
                  this.grid.expiry = 0;
                  if (added && data[i + 2] != 0) {
                     GasSection section = this.grid.section(x, y, z);
                     int slot = section.slotOf(cell, gasId);
                     section.flags[slot] = (byte)data[i + 2];
                     section.heat[slot] = (short)(data[i + 2] >>> 8);
                  }
               }
            }
         }
      }
   }

   public void onChunkUnload(LevelChunk chunk) {
      ChunkPos pos = chunk.getPos();
      GasGrid.Column column = (GasGrid.Column)this.grid.columns.get(GasGrid.columnKey(pos.x, pos.z));
      if (column != null) {
         if (chunk.isUnsaved()) {
            column.unloading = true;
         } else {
            this.grid.columns.remove(GasGrid.columnKey(pos.x, pos.z));
         }
      }
   }

   public void sendChunkTo(ServerPlayer player, ChunkPos pos) {
      GasGrid.Column column = (GasGrid.Column)this.grid.columns.get(GasGrid.columnKey(pos.x, pos.z));
      if (column != null) {
         ObjectIterator var4 = column.sections.values().iterator();

         while (var4.hasNext()) {
            GasSection section = (GasSection)var4.next();
            PacketDistributor.sendToPlayer(player, GasCellsPacket.ofWhole(section));
         }
      }
   }

   private static final class Loss {
      long volume;
      long x;
      long y;
      long z;
   }

   private record LossKey(int cx, int cz, int gasId, int cause) {
   }
}
