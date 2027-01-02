package com.wf.wflib.flag;

import com.wf.wflib.compat.api.WarforgeCompat;
import com.wf.wflib.flag.api.FlagChoice;
import com.wf.wflib.flag.api.FlagContent;
import com.wf.wflib.flag.api.FlagDefaults;
import com.wf.wflib.flag.api.FlagImage;
import com.wf.wflib.flag.client.FlagHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

public class FlagItem extends Item {
    private static final int FACTION_POLL = 20;

    public final boolean painted;

    public FlagItem(boolean painted) {
        super(new Properties().stacksTo(16));
        this.painted = painted;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!painted && !player.isSecondaryUseActive() && stack.has(FlagContent.FLAG_CHOICE.get())) {
            player.startUsingItem(hand);
            return InteractionResultHolder.consume(stack);
        }
        if (level.isClientSide()) {
            FlagHand.use(player, hand, stack);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        if (context.getLevel().isClientSide()) {
            FlagHand.useOn(player, context.getHand(), context.getItemInHand());
        }
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide());
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return painted ? UseAnim.NONE : UseAnim.SPEAR;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return painted ? 0 : 72000;
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (level.isClientSide() || entity.tickCount % FACTION_POLL != 0) {
            return;
        }
        FlagChoice choice = stack.get(FlagContent.FLAG_CHOICE.get());
        String flag = choice != null && choice.image() instanceof FlagImage.Faction faction ? WarforgeCompat.factionFlag(faction.id()) : "";
        if (!flag.equals(stack.getOrDefault(FlagContent.FACTION_FLAG.get(), ""))) {
            stack.set(FlagContent.FACTION_FLAG.get(), flag.isEmpty() ? null : flag);
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        FlagChoice choice = stack.get(FlagContent.FLAG_CHOICE.get());
        if (choice != null) {
            lines.add(Component.translatable(choice.banner() ? "flag_item.wflib.choice_banner" : "flag_item.wflib.choice", name(choice.image()),
                    Component.translatable("flag_size.wflib." + choice.size().getSerializedName()))
                    .withStyle(ChatFormatting.GRAY));
        }
        lines.add(Component.translatable(painted ? "flag_item.wflib.hint" : "flag_item.wflib.hint_cloth").withStyle(ChatFormatting.DARK_GRAY));
    }

    public static Component name(FlagImage image) {
        return switch (image) {
            case FlagImage.Faction ignored -> Component.translatable("flag_item.wflib.faction");
            case FlagImage.Resource resource -> {
                String path = resource.id().getPath();
                yield Component.translatableWithFallback(resource.id().toLanguageKey("flag").replace('/', '.'),
                        path.startsWith(FlagDefaults.CUSTOM) ? path.substring(FlagDefaults.CUSTOM.length()).replace('_', ' ') : path);
            }
        };
    }
}
