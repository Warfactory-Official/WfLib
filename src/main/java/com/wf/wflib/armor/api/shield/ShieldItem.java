package com.wf.wflib.armor.api.shield;

import com.wf.wflib.core.api.WFLib;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.ItemAbility;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Ballistic shield: used = raised. Rounds and fragments meet {@link #plate}; vanilla blocking keeps melee and arrows. */
public class ShieldItem extends Item {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(WFLib.MODID);

    /** Body: every pistol load to .50 AE (6.9 mm) stopped, rifle ball (~10 mm) through at ~half speed; viewport: to .357. */
    public static final DeferredHolder<Item, ShieldItem> RIOT = ITEMS.register("riot_shield",
            () -> new ShieldItem(new ShieldPlate(0.56, 1.0, 7.0, 5.0, 0.17, 0.25, 0.43),
                    new Properties().durability(400)));

    private final ShieldPlate plate;

    public ShieldItem(ShieldPlate plate, Properties properties) {
        super(properties);
        this.plate = plate;
    }

    public ShieldPlate plate() {
        return plate;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (Shields.stowed(player)) {
            return InteractionResultHolder.fail(stack);
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return 72000;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.BLOCK;
    }

    @Override
    public boolean canPerformAction(ItemStack stack, ItemAbility ability) {
        return ItemAbilities.DEFAULT_SHIELD_ACTIONS.contains(ability);
    }
}
