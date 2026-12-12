package com.wf.wflib.resistance.client;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

public final class ResistanceTooltip {
    private static final float THRESHOLD = 30.0F;

    private ResistanceTooltip() {}

    public static void onItemTooltip(ItemTooltipEvent event) {
        if (!(event.getItemStack().getItem() instanceof BlockItem item)) {
            return;
        }
        float resistance = item.getBlock().getExplosionResistance();
        if (resistance > THRESHOLD) {
            event.getToolTip().add(Component.translatable("tooltip.wflib.blast_resistance",
                    resistance == Math.floor(resistance) ? String.valueOf((int) resistance) : String.valueOf(resistance))
                    .withStyle(ChatFormatting.GOLD));
        }
    }
}
