package com.wf.wflib.gas.block;


import com.wf.wflib.gas.api.GasBehavior;
import com.wf.wflib.gas.block.GasBlockEntity;
import com.wf.wflib.gas.content.EngineBlockEntities;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public class GasBlock extends Block implements EntityBlock {
   private final GasBehavior behavior;

   public GasBlock(Properties properties, GasBehavior behavior) {
      super(properties);
      this.behavior = behavior;
   }

   public static GasBlock create(GasBehavior behavior) {
      return new GasBlock(Properties.of().mapColor(MapColor.COLOR_GRAY).noCollission().strength(100.0F).noLootTable().pushReaction(PushReaction.DESTROY), behavior);
   }

   public MutableComponent getName() {
      String name = this.behavior.displayName();
      if (name == null) {
         return super.getName();
      } else {
         return this.behavior.nameWins() ? Component.literal(name) : Component.translatableWithFallback(this.getDescriptionId(), name);
      }
   }

   public GasBehavior getBehavior() {
      return this.behavior;
   }

   protected RenderShape getRenderShape(BlockState state) {
      return RenderShape.INVISIBLE;
   }

   protected boolean canBeReplaced(BlockState state, BlockPlaceContext useContext) {
      return true;
   }

   protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
      return Shapes.empty();
   }

   protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
      return Shapes.empty();
   }

   @Nullable
   public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
      return new GasBlockEntity(pos, state);
   }

   @Nullable
   public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
      return level.isClientSide ? null : createTicker(type, (BlockEntityType)EngineBlockEntities.GAS_BLOCK_ENTITY.get(), GasBlockEntity::serverTick);
   }

   @Nullable
   private static <T extends BlockEntity, E extends BlockEntity> BlockEntityTicker<T> createTicker(
      BlockEntityType<T> type, BlockEntityType<E> expected, BlockEntityTicker<E> ticker
   ) {
      return type == expected ? (BlockEntityTicker<T>) ticker : null;
   }
}
