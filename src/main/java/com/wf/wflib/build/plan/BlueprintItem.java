package com.wf.wflib.build.plan;

import com.wf.wflib.build.api.BlueprintArea;
import com.wf.wflib.build.api.BlueprintSpot;
import com.wf.wflib.build.api.BlueprintRef;
import com.wf.wflib.build.BuildSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.List;

/** Blank: marks an area. Written: names a stored blueprint. */
public final class BlueprintItem extends Item {

    public BlueprintItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        ItemStack stack = context.getItemInHand();
        if (context.getPlayer() == null) {
            return InteractionResult.PASS;
        }
        if (context.getPlayer() instanceof ServerPlayer player) {
            BlueprintRef ref = stack.get(BuildSystem.BLUEPRINT);
            if (ref == null) {
                mark(player, stack, context.getClickedPos());
            } else {
                BlueprintSpot old = stack.get(BuildSystem.SPOT);
                BlueprintSpot spot = old != null && player.isSecondaryUseActive() ? old.turned(ref.size())
                        : BlueprintSpot.before(player.level().dimension(), context.getClickedPos().relative(context.getClickedFace()),
                                player.getDirection(), ref.size(), old == null ? Rotation.NONE : old.turn());
                stack.set(BuildSystem.SPOT, spot);
                player.displayClientMessage(place(spot), true);
            }
        }
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }

    static void mark(ServerPlayer player, ItemStack stack, BlockPos pos) {
        BlueprintArea old = stack.get(BuildSystem.AREA);
        if (old == null || old.closed() || !old.level().equals(player.level().dimension())) {
            stack.set(BuildSystem.AREA, new BlueprintArea(player.level().dimension(), pos, pos, false));
            player.displayClientMessage(Component.translatable("wflib.blueprint.first"), true);
            return;
        }
        BlueprintArea area = new BlueprintArea(old.level(), old.from(), pos, true);
        BoundingBox box = area.box();
        if (!BlueprintArea.fits(box)) {
            player.displayClientMessage(Component.translatable("wflib.blueprint.too_large",
                    BlueprintConfig.limits().side(), BlueprintConfig.limits().volume()), true);
            return;
        }
        stack.set(BuildSystem.AREA, area);
        player.displayClientMessage(Component.translatable("wflib.blueprint.second", box.getXSpan(), box.getYSpan(), box.getZSpan()), true);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer server) {
            BlueprintDesk.show(server, hand, Component.empty());
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public Component getName(ItemStack stack) {
        BlueprintRef ref = stack.get(BuildSystem.BLUEPRINT);
        return ref == null || ref.name().isEmpty() ? super.getName(stack)
                : Component.translatable("item.wflib.building_blueprint.named", ref.name());
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return stack.has(BuildSystem.BLUEPRINT);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        BlueprintRef ref = stack.get(BuildSystem.BLUEPRINT);
        lines.add((ref == null ? Component.translatable("wflib.blueprint.hint") : size(ref)).withStyle(ChatFormatting.GRAY));
        if (ref != null) {
            lines.add(Component.translatable("wflib.blueprint.place_hint").withStyle(ChatFormatting.GRAY));
        }
    }

    public static MutableComponent place(BlueprintSpot spot) {
        return Component.translatable("wflib.blueprint.spot", spot.corner().getX(), spot.corner().getY(), spot.corner().getZ(), spot.degrees());
    }

    public static MutableComponent size(BlueprintRef ref) {
        return Component.translatable("wflib.blueprint.size", ref.size().getX(), ref.size().getY(), ref.size().getZ(), ref.blocks());
    }
}
