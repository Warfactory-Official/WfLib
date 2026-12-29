package com.wf.wflib.gas.worldgen;

import com.wf.wflib.platform.world.Levels;
import com.mojang.serialization.Codec;
import com.wf.wflib.gas.api.RegisteredGas;
import com.wf.wflib.gas.rules.GasProperties;
import com.wf.wflib.gas.rules.GasSpawner;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayDeque;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

public class GasGeodeFeature extends Feature<NoneFeatureConfiguration> {
   private static final int RAY_LENGTH = 4;
   private static final int REQUIRED_DIRECTIONS = 4;
   private static final float FILL_CHANCE = 0.5F;
   private static final int ANCHOR_MAX_CELLS = 1024;
   private static final int ANCHOR_MAX_RADIUS = 12;

   public GasGeodeFeature(Codec<NoneFeatureConfiguration> codec) {
      super(codec);
   }

   public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
      if (!GasProperties.worldGenEnabled()) {
         return false;
      }

      WorldGenLevel level = context.level();
      BlockPos origin = context.origin();
      if (!level.getBlockState(origin).isAir() || !isInsideGeode(level, origin)) {
         return false;
      }

      if (!rollFillDecision(level, origin)) {
         return false;
      }

      RandomSource random = context.random();
      int min = GasProperties.geodeMinAmount();
      int max = Math.max(min, GasProperties.geodeMaxAmount());
      int amount = min + random.nextInt(max - min + 1);
      RegisteredGas gas = GasPocketFeature.pick(level, origin, random, true);
      if (gas == null) {
         return false;
      }

      GasSpawner.Result result = GasSpawner.spawnPocket(level, origin, gas.block(), amount);
      return result.cellsFilled() > 0;
   }

   private static boolean rollFillDecision(WorldGenLevel level, BlockPos origin) {
      return WorldgenHash.unitFloat(level.getSeed(), geodeAnchor(level, origin)) < 0.5F;
   }

   private static long geodeAnchor(WorldGenLevel level, BlockPos origin) {
      ArrayDeque<BlockPos> frontier = new ArrayDeque<>();
      LongOpenHashSet visited = new LongOpenHashSet();
      frontier.add(origin);
      visited.add(origin.asLong());
      long anchor = origin.asLong();

      while (!frontier.isEmpty()) {
         BlockPos current = frontier.poll();

         for (Direction dir : Direction.values()) {
            BlockPos next = current.relative(dir);
            long key = next.asLong();
            if (!visited.contains(key) && level.getBlockState(next).isAir()) {
               if (visited.size() >= 1024
                  || Math.abs(next.getX() - origin.getX()) > 12
                  || Math.abs(next.getY() - origin.getY()) > 12
                  || Math.abs(next.getZ() - origin.getZ()) > 12) {
                  return Levels.chunkKey(origin.getX() >> 4, origin.getZ() >> 4);
               }

               visited.add(key);
               frontier.add(next);
               anchor = Math.min(anchor, key);
            }
         }
      }

      return anchor;
   }

   private static boolean isInsideGeode(WorldGenLevel level, BlockPos pos) {
      int hits = 0;

      for (Direction dir : Direction.values()) {
         if (hasGeodeBlockInDirection(level, pos, dir)) {
            if (++hits >= 4) {
               return true;
            }
         }
      }

      return false;
   }

   private static boolean hasGeodeBlockInDirection(WorldGenLevel level, BlockPos pos, Direction dir) {
      MutableBlockPos cursor = pos.mutable();

      for (int i = 1; i <= 4; i++) {
         cursor.move(dir);
         if (isGeodeBlock(level.getBlockState(cursor))) {
            return true;
         }
      }

      return false;
   }

   private static boolean isGeodeBlock(BlockState state) {
      return state.is(Blocks.AMETHYST_BLOCK) || state.is(Blocks.BUDDING_AMETHYST) || state.is(Blocks.CALCITE) || state.is(Blocks.SMOOTH_BASALT);
   }
}
