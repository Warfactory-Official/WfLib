package com.wf.wflib.backpack.api;

import com.wf.wflib.armor.ArmorSystem;
import com.wf.wflib.armor.api.ArmorTooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * {@link WornGear#CARRIER}: armour over the chest garment on the torso; protection = {@code ArmorProfiles} spec of
 * this item, plus {@link BackpackSpec.Pouch#armor} pouch contents behind it.
 */
public abstract class CarrierItem extends BackpackItem {

    protected CarrierItem(Properties properties) {
        super(properties);
    }

    @Override
    public WornGear gear() {
        return WornGear.CARRIER;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        if (ArmorSystem.active()) ArmorTooltip.append(stack, tooltip, flag);
        super.appendHoverText(stack, context, tooltip, flag);
    }
}
