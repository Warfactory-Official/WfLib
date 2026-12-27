package com.wf.wflib.fire;

import com.wf.wflib.fire.api.FireSounds;
import com.wf.wflib.mist.api.WFFluids;
import com.wf.wflib.mist.api.spray.SprayStream;
import com.wf.wflib.mist.api.spray.Sprays;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

final class ExtinguisherItem extends Item {
    static final int CHARGE_TICKS = 300;
    private static final float SPREAD_DEG = 24;
    private static final int PARCELS = 9;

    ExtinguisherItem(Properties properties) {
        super(properties);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity user) {
        return 72_000;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.NONE;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(player.getItemInHand(hand));
    }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int left) {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        Vec3 look = user.getLookAngle();
        Sprays.jet(server, SprayStream.of(user), WFFluids.FOAM.get(), user.getEyePosition().add(look.scale(0.6)).add(0, -0.25, 0),
                look, SPREAD_DEG, PARCELS);
        if (left % 8 == 0) {
            level.playSound(null, user, FireSounds.EXTINGUISHER.get(), SoundSource.PLAYERS, 1, 1);
        }
        stack.hurtAndBreak(1, user, LivingEntity.getSlotForHand(user.getUsedItemHand()));
    }
}
