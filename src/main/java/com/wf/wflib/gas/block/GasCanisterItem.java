package com.wf.wflib.gas.block;

import com.wf.wflib.gas.rules.GasSpawner;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult.Type;

public class GasCanisterItem extends Item {
   private static final int SPAWN_AMOUNT = 50000;
   private final Supplier<Block> gasBlock;

   public GasCanisterItem(Properties properties, Supplier<Block> gasBlock) {
      super(properties);
      this.gasBlock = gasBlock;
   }

   public Component getName(ItemStack stack) {
      Block block = this.gasBlock.get();
      return (Component)(Language.getInstance().has(this.getDescriptionId()) && !(block instanceof GasBlock gas && gas.getBehavior().nameWins())
         ? super.getName(stack)
         : Component.translatable("item.wflib.gas_canister", new Object[]{block.getName()}));
   }

   public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
      ItemStack stack = player.getItemInHand(hand);
      if (!level.isClientSide && level instanceof ServerLevel serverLevel) {
         BlockHitResult hit = getPlayerPOVHitResult(level, player, Fluid.NONE);
         BlockPos origin = hit.getType() == Type.BLOCK ? hit.getBlockPos().relative(hit.getDirection()) : player.blockPosition();
         GasSpawner.spawnPocket(serverLevel, origin, this.gasBlock.get(), 50000);
         }
      return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
   }
}
