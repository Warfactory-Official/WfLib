package com.wf.wflib.soldier;

import com.wf.wflib.platform.world.Actors;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Places a {@link TestPlayers} body facing whoever placed it. */
final class TestPlayerEgg extends Item {
    TestPlayerEgg(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext c) {
        if (c.getPlayer() == null || Actors.mortal(c.getPlayer())) return InteractionResult.FAIL;
        if (c.getPlayer() instanceof ServerPlayer p) {
            var pos = c.getClickedPos();
            if (!c.getLevel().getBlockState(pos).getCollisionShape(c.getLevel(), pos).isEmpty()) pos = pos.relative(c.getClickedFace());
            TestPlayers.spawn(p, Vec3.atBottomCenterOf(pos), p.getYRot() + 180,
                    p.isShiftKeyDown() ? TestPlayers.Drill.STRAFE : TestPlayers.Drill.STAND);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("item.wflib.test_player_spawn_egg.tooltip"));
        lines.add(Component.translatable("item.wflib.test_player_spawn_egg.sneak"));
    }
}
