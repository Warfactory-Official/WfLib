package com.wf.wflib.nvg.api;

import com.wf.wflib.nvg.NvgCurios;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

import java.util.List;
import java.util.function.Consumer;

/** The NVG on an entity's head: worn standalone, built into the helmet, mounted on it, or in the Curios head slot. */
public final class NvgWorn {
    private NvgWorn() {
    }

    /** Read-only (mounted: the component's own stack); write through {@link #set}. */
    public static ItemStack nvg(LivingEntity entity) {
        ItemStack head = entity.getItemBySlot(EquipmentSlot.HEAD);
        if (isGoggle(head)) {
            return head;
        }
        ItemStack mounted = mounted(head);
        return mounted.isEmpty() ? NvgCurios.stack(entity) : mounted;
    }

    public static NvgState state(LivingEntity entity) {
        return state(nvg(entity));
    }

    public static NvgState state(ItemStack nvg) {
        return nvg.getOrDefault(NvgComponents.STATE.get(), NvgState.UP);
    }

    public static boolean down(LivingEntity entity) {
        ItemStack nvg = nvg(entity);
        return !nvg.isEmpty() && state(nvg).down();
    }

    /** Server-synced; false => tubes and illuminator dead. */
    public static boolean powered(ItemStack nvg) {
        return nvg.has(NvgComponents.POWERED.get());
    }

    public static boolean powered(LivingEntity entity) {
        return powered(nvg(entity));
    }

    /** No NVG => no-op. Fires an equipment change (same item). */
    public static void set(LivingEntity entity, NvgState state) {
        edit(entity, nvg -> nvg.set(NvgComponents.STATE.get(), state));
    }

    /** Writes the worn NVG stack back to wherever it sits; no NVG => no-op. */
    public static void edit(LivingEntity entity, Consumer<ItemStack> write) {
        ItemStack head = entity.getItemBySlot(EquipmentSlot.HEAD);
        if (isGoggle(head)) {
            write.accept(head);
            return;
        }
        ItemContainerContents mount = head.get(NvgComponents.MOUNT.get());
        if (mount == null) {
            ItemStack worn = NvgCurios.stack(entity);
            if (!worn.isEmpty()) {
                write.accept(worn);
            }
            return;
        }
        ItemStack nvg = mount.copyOne();
        write.accept(nvg);
        head.set(NvgComponents.MOUNT.get(), ItemContainerContents.fromItems(List.of(nvg)));
    }

    /** Standalone goggle or a helmet with a built-in one. */
    public static boolean isGoggle(ItemStack stack) {
        return stack.getItem() instanceof NvgItem || NvgBuiltIn.optics(stack.getItem()) != null;
    }

    /** Mounted NVG, or EMPTY. Read-only: the component's own stack. */
    public static ItemStack mounted(ItemStack helmet) {
        ItemContainerContents mount = helmet.get(NvgComponents.MOUNT.get());
        if (mount == null) {
            return ItemStack.EMPTY;
        }
        for (ItemStack stack : mount.nonEmptyItems()) {
            return stack;
        }
        return ItemStack.EMPTY;
    }

    /** Fresh NVG stack leaving a head: flipped up. */
    static ItemStack raised(ItemStack nvg) {
        nvg.set(NvgComponents.STATE.get(), state(nvg).withDown(false));
        return nvg;
    }
}
