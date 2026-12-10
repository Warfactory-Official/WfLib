package com.wf.wflib.backpack.api;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * Worn in {@link #gear}'s slot (key {@code key.wflib.<gear>}); contents in {@link Backpacks#CONTENTS}.
 * {@link #model}: glTF drawn on the wearer's body bone (armour frame); null => not drawn.
 */
public abstract class BackpackItem extends Item {

    protected BackpackItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    public abstract BackpackSpec spec();

    public WornGear gear() {
        return WornGear.BACKPACK;
    }

    @Nullable
    public abstract ResourceLocation model();

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        BackpackSpec s = spec();
        if (s.slots() == 0) {
            return;
        }
        tooltip.add(Component.translatable("wflib.backpack.tooltip", gear().used(stack), s.slots(),
                String.format(Locale.ROOT, "%.1f", gear().loadKg(stack)),
                s.maxLoadKg() > 0 ? String.format(Locale.ROOT, "%.0f", s.maxLoadKg()) : "-",
                Math.round(s.contentWeight() * 100)));
        s.limits().forEach(l -> tooltip.add(Component.translatable("wflib.backpack.limit", l.max(), l.name())));
        s.pouches().forEach(p -> tooltip.add(Component.translatable("wflib.backpack.pouch", p.count(), p.name())));
    }
}
