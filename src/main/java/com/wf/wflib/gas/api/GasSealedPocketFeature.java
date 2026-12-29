package com.wf.wflib.gas.api;

import com.wf.wflib.platform.world.Levels;
import com.mojang.serialization.Codec;
import com.wf.wflib.gas.block.GasBlockEntity;
import com.wf.wflib.gas.worldgen.GasPocketFeature;
import com.wf.wflib.gas.worldgen.WorldgenHash;
import com.wf.wflib.gas.rules.GasProperties;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

public class GasSealedPocketFeature extends Feature<NoneFeatureConfiguration> {
   private static final long SALT = 6201837L;
   private static final int MAX_OPEN_SHELL_DIVISOR = 4;

   protected long salt() {
      return 6201837L;
   }

   protected int rarity() {
      return GasProperties.sealedPocketRarity();
   }

   protected int radiusMin() {
      return GasProperties.sealedRadiusMin();
   }

   protected int radiusMax() {
      return GasProperties.sealedRadiusMax();
   }

   protected int pressureMin() {
      return GasProperties.sealedPressureMin();
   }

   protected int pressureMax() {
      return GasProperties.sealedPressureMax();
   }

   @Nullable
   protected Block pickGas(RandomSource random) {
      return null;
   }

   public GasSealedPocketFeature(Codec<NoneFeatureConfiguration> codec) {
      super(codec);
   }

   public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
      if (!GasProperties.worldGenEnabled()) {
         return false;
      }

      WorldGenLevel level = context.level();
      BlockPos origin = context.origin();
      long chunkKey = Levels.chunkKey(origin.getX() >> 4, origin.getZ() >> 4);
      if (WorldgenHash.unitFloat(level.getSeed(), chunkKey ^ this.salt()) >= 1.0F / this.rarity()) {
         return false;
      }

      if (!level.getBlockState(origin).is(BlockTags.BASE_STONE_OVERWORLD)) {
         return false;
      }

      RandomSource random = context.random();
      Block gas = this.pickGas(random);
      GasPockets pockets = GasPockets.NONE;
      if (gas == null) {
         RegisteredGas drawn = GasPocketFeature.pick(level, origin, random, true);
         if (drawn == null) {
            return false;
         }

         gas = drawn.block();
         pockets = drawn.behavior().pockets();
      }

      GasPockets.Range radius = pockets.radius() != null
         ? pockets.radius()
         : new GasPockets.Range(this.radiusMin(), Math.max(this.radiusMin(), this.radiusMax()));
      List<BlockPos> interior = shape(origin, radius.pick(random), random);
      if (interior.isEmpty()) {
         return false;
      }

      Set<BlockPos> inside = new HashSet<>(interior);
      List<BlockPos> toClose = new ArrayList<>();
      Set<BlockPos> shell = new HashSet<>();

      for (BlockPos pos : interior) {
         if (!canReplace(level, pos)) {
            return false;
         }

         for (Direction dir : Direction.values()) {
            BlockPos next = pos.relative(dir);
            if (!inside.contains(next) && shell.add(next)) {
               if (level.isOutsideBuildHeight(next) || !canReplace(level, next)) {
                  return false;
               }

               if (!level.getBlockState(next).canOcclude()) {
                  toClose.add(next);
               }
            }
         }
      }

      if (toClose.size() * 4 > shell.size()) {
         return false;
      }

      for (BlockPos pos : toClose) {
         level.setBlock(pos, (pos.getY() < 0 ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState(), 2);
      }

      GasPockets.Range range = pockets.pressure() != null
         ? pockets.pressure()
         : new GasPockets.Range(this.pressureMin(), Math.max(this.pressureMin(), this.pressureMax()));
      int pressure = range.pick(random);

      for (BlockPos pos : interior) {
         level.setBlock(pos, gas.defaultBlockState(), 2);
         GasBlockEntity entity = GasBlockEntity.find(level, pos);
         if (entity != null) {
            entity.setAmount(pressure);
         }
      }

      return true;
   }

   private static List<BlockPos> shape(BlockPos origin, int radius, RandomSource random) {
      int spheres = 3 + random.nextInt(3);
      float[][] centers = new float[spheres][4];

      for (int i = 0; i < spheres; i++) {
         float size = radius * (0.45F + random.nextFloat() * 0.3F);
         float reach = Math.max(0.0F, radius - size);
         centers[i][0] = (random.nextFloat() * 2.0F - 1.0F) * reach;
         centers[i][1] = (random.nextFloat() * 2.0F - 1.0F) * reach * 0.6F;
         centers[i][2] = (random.nextFloat() * 2.0F - 1.0F) * reach;
         centers[i][3] = size * size;
      }

      List<BlockPos> cells = new ArrayList<>();

      for (int dx = -radius; dx <= radius; dx++) {
         for (int dy = -radius; dy <= radius; dy++) {
            for (int dz = -radius; dz <= radius; dz++) {
               for (float[] center : centers) {
                  float x = dx - center[0];
                  float y = (dy - center[1]) * 1.3F;
                  float z = dz - center[2];
                  if (x * x + y * y + z * z <= center[3]) {
                     cells.add(origin.offset(dx, dy, dz));
                     break;
                  }
               }
            }
         }
      }

      return cells;
   }

   private static boolean canReplace(WorldGenLevel level, BlockPos pos) {
      BlockState state = level.getBlockState(pos);
      return !state.hasBlockEntity() && state.getDestroySpeed(level, pos) >= 0.0F;
   }
}
