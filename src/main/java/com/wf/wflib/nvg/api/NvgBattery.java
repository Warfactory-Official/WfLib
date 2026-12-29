package com.wf.wflib.nvg.api;

import com.wf.wflib.armor.api.exo.ArmorBattery;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

import java.util.List;

/** The battery of a goggle stack (standalone, mounted, or a built-in helmet). */
public final class NvgBattery {
    private NvgBattery() {
    }

    /** Copy of the held battery, or EMPTY. */
    public static ItemStack get(ItemStack nvg) {
        ItemContainerContents held = nvg.get(NvgComponents.BATTERY.get());
        return held == null ? ItemStack.EMPTY : held.copyOne();
    }

    public static void set(ItemStack nvg, ItemStack battery) {
        if (battery.isEmpty()) {
            nvg.remove(NvgComponents.BATTERY.get());
        } else {
            nvg.set(NvgComponents.BATTERY.get(), ItemContainerContents.fromItems(List.of(battery)));
        }
    }

    /** Energy per second in the exo config unit, illuminator excluded. */
    public static double draw(ItemStack nvg) {
        ResourceLocation optics = NvgBuiltIn.optics(nvg.getItem());
        return (optics == null ? nvg.getItem() : BuiltInRegistries.ITEM.get(optics)) instanceof NvgItem item
                ? item.drawPerSecond() : NvgItem.DRAW;
    }

    /**
     * Right-click on a goggle: battery on the cursor = swap, empty cursor = take out.
     *
     * @param target stack holding {@code nvg}: itself, or the helmet it is mounted on
     * @return false => not a battery gesture
     */
    public static boolean click(ItemStack target, ItemStack cursor, Slot slot, Player player, SlotAccess access) {
        ItemStack mounted = NvgWorn.isGoggle(target) ? ItemStack.EMPTY : NvgWorn.mounted(target);
        ItemStack nvg = mounted.isEmpty() ? target : mounted.copy();
        if (!NvgWorn.isGoggle(nvg) || target.getCount() != 1 || !slot.allowModification(player)) {
            return false;
        }
        ItemStack held = get(nvg);
        if (cursor.isEmpty()) {
            if (held.isEmpty()) {
                return false;
            }
            set(nvg, ItemStack.EMPTY);
            access.set(held);
        } else if (!ArmorBattery.accepts(cursor)) {
            return false;
        } else if (held.isEmpty()) {
            set(nvg, cursor.split(1));
        } else if (cursor.getCount() == 1) {
            set(nvg, cursor.copy());
            access.set(held);
        } else {
            return true;
        }
        if (!mounted.isEmpty()) {
            target.set(NvgComponents.MOUNT.get(), ItemContainerContents.fromItems(List.of(nvg)));
        }
        slot.setChanged();
        player.playSound(SoundEvents.ARMOR_EQUIP_IRON.value(), 0.5f, 1.8f);
        return true;
    }

    public static void appendTooltip(ItemStack nvg, List<Component> tooltip) {
        ItemStack battery = get(nvg);
        tooltip.add(battery.isEmpty()
                ? Component.translatable("item.wflib.nvg.no_battery")
                : Component.translatable("item.wflib.nvg.battery", battery.getHoverName(),
                        (int) Math.ceil(ArmorBattery.fraction(battery) * 100.0)));
        tooltip.add(Component.translatable("item.wflib.nvg.swap"));
    }
}
