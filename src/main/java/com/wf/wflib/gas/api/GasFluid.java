package com.wf.wflib.gas.api;

import com.wf.wflib.platform.ids.Ids;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.fluids.FluidType.Properties;

final class GasFluid extends Fluid {
   private final FluidType type;

   GasFluid(FluidType type) {
      this.type = type;
   }

   static FluidType type(final RegisteredGas gas) {
      final GasBehavior behavior = gas.behavior();
      Properties properties = Properties.create()
         .density(behavior.density() < 1.0F ? -1 : 1)
         .viscosity(200)
         .temperature(293)
         .canSwim(false)
         .canDrown(false)
         .canPushEntity(false)
         .canConvertToSource(false);
      return new FluidType(properties) {
         public Component getDescription() {
            return gas.block().getName();
         }

         public Component getDescription(FluidStack stack) {
            return this.getDescription();
         }

         public String getDescriptionId() {
            return gas.block().getDescriptionId();
         }

      };
   }

   public FluidType getFluidType() {
      return this.type;
   }

   public Item getBucket() {
      return Items.AIR;
   }

   protected boolean canBeReplacedWith(FluidState state, BlockGetter level, BlockPos pos, Fluid fluid, Direction direction) {
      return true;
   }

   protected Vec3 getFlow(BlockGetter level, BlockPos pos, FluidState state) {
      return Vec3.ZERO;
   }

   public int getTickDelay(LevelReader level) {
      return 0;
   }

   protected float getExplosionResistance() {
      return 0.0F;
   }

   public float getHeight(FluidState state, BlockGetter level, BlockPos pos) {
      return 0.0F;
   }

   public float getOwnHeight(FluidState state) {
      return 0.0F;
   }

   protected BlockState createLegacyBlock(FluidState state) {
      return Blocks.AIR.defaultBlockState();
   }

   public boolean isSource(FluidState state) {
      return true;
   }

   public int getAmount(FluidState state) {
      return 8;
   }

   public VoxelShape getShape(FluidState state, BlockGetter level, BlockPos pos) {
      return Shapes.empty();
   }
}
