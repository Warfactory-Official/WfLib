package com.wf.wflib.nvg.api;

import com.wf.wflib.armor.api.ArmorMaterials;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Image-intensifier goggle. Head slot standalone (harness), or mounted on an {@link
 * com.wf.wflib.armor.api.ArmorPreset#nvgMount()} helmet. Optics: client resource {@code <ns>:nvg/<path>.json}.
 * ArmorItem: a plain head item renders through {@code CustomHeadLayer} as an item model, not the harness.
 */
public class NvgItem extends ArmorItem {
    /** Default {@link #drawPerSecond}. */
    public static final double DRAW = 8.0;

    private final double drawPerSecond;

    /** @param drawPerSecond energy per second while down, exo config unit */
    public NvgItem(Properties properties, double drawPerSecond) {
        super(ArmorMaterials.NVG, Type.HELMET, properties);
        this.drawPerSecond = drawPerSecond;
    }

    public double drawPerSecond() {
        return drawPerSecond;
    }

    @Override
    public boolean overrideOtherStackedOnMe(ItemStack stack, ItemStack other, Slot slot, ClickAction action,
                                            Player player, SlotAccess access) {
        return action == ClickAction.SECONDARY && NvgBattery.click(stack, other, slot, player, access);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        NvgState state = NvgWorn.state(stack);
        tooltip.add(Component.translatable("item.wflib.nvg.gain", Math.round(state.gain() * 100.0f)));
        if (state.ir()) {
            tooltip.add(Component.translatable("item.wflib.nvg.ir"));
        }
        NvgBattery.appendTooltip(stack, tooltip);
    }
}
