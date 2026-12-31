package com.wf.wflib.colony;

import com.wf.wflib.colony.api.GlyphidEggs;
import com.wf.wflib.platform.world.Levels;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

public final class GlyphidEggItem extends Item {

    public GlyphidEggItem(Properties props) {
        super(props);
    }

    static Component casteName(ResourceLocation caste) {
        return Component.translatableWithFallback("glyphid.caste." + caste.getNamespace() + "." + caste.getPath(), caste.getPath());
    }

    @Override
    public Component getName(ItemStack stack) {
        return GlyphidEggs.royal(stack) ? Component.translatable("item.wflib.glyphid_egg.royal")
                : Component.translatable("item.wflib.glyphid_egg.of", casteName(GlyphidEggs.caste(stack)));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        if (GlyphidEggs.isCold(stack)) {
            lines.add(Component.translatable("item.wflib.glyphid_egg.cold", minutes(GlyphidEggs.left(stack, 0)))
                    .withStyle(ChatFormatting.AQUA));
        } else if (context.level() != null) {
            long left = GlyphidEggs.left(stack, Levels.time(context.level()));
            lines.add((left <= 0 ? Component.translatable("item.wflib.glyphid_egg.due")
                    : Component.translatable("item.wflib.glyphid_egg.warm", minutes(left)))
                    .withStyle(left <= EggWatch.WARN[0] ? ChatFormatting.RED : ChatFormatting.GOLD));
        }
        if (GlyphidEggs.royal(stack)) {
            lines.add(Component.translatable("item.wflib.glyphid_egg.royal.use").withStyle(ChatFormatting.GRAY));
        }
    }

    static long minutes(long ticks) {
        return Math.ceilDiv(ticks, 1200L);
    }

    @Override
    public boolean onEntityItemUpdate(ItemStack stack, ItemEntity entity) {
        if (entity.tickCount % EggWatch.INTERVAL == 0 && entity.level() instanceof ServerLevel level) {
            EggWatch.onGround(level, entity);
        }
        return false;
    }
}
