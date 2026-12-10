package com.wf.wflib.armor.api.module;

import com.wf.wflib.armor.ArmorComponents;
import com.wf.wflib.core.api.OrderedRegistry;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Module slots of armour pieces: layout per item id (re-authorable, content reload), contents on the stack
 * ({@link ArmorComponents#MODULES}, flattened slot order). What a module does: {@code artifact.api.Modules}.
 */
public final class ModuleSlots {
    /** Whether {@code module} goes in a {@code kind} slot of {@code host}. */
    public interface Fit {
        boolean fits(ItemStack host, ResourceLocation kind, ItemStack module);
    }

    /** Any true answer => fits. */
    public static final OrderedRegistry<Fit> FITS = OrderedRegistry.create("armor", "module fits");
    private static final Map<ResourceLocation, List<ModuleSlot>> LAYOUTS = new ConcurrentHashMap<>();

    private ModuleSlots() {
    }

    public static void author(ResourceLocation item, List<ModuleSlot> slots) {
        if (slots.isEmpty()) {
            LAYOUTS.remove(item);
        } else {
            LAYOUTS.put(item, List.copyOf(slots));
        }
    }

    public static List<ModuleSlot> of(ItemStack host) {
        return host.isEmpty() || LAYOUTS.isEmpty() ? List.of()
                : LAYOUTS.getOrDefault(BuiltInRegistries.ITEM.getKey(host.getItem()), List.of());
    }

    public static int count(ItemStack host) {
        int n = 0;
        for (ModuleSlot s : of(host)) {
            n += s.count();
        }
        return n;
    }

    @Nullable
    public static ResourceLocation kind(ItemStack host, int index) {
        int i = index;
        for (ModuleSlot s : of(host)) {
            if (i < s.count()) {
                return s.kind();
            }
            i -= s.count();
        }
        return null;
    }

    /** Copy of the module at {@code index}; EMPTY when none. */
    public static ItemStack get(ItemStack host, int index) {
        ItemContainerContents c = host.get(ArmorComponents.MODULES.get());
        if (c == null || index < 0 || index >= c.getSlots()) {
            return ItemStack.EMPTY;
        }
        return c.getStackInSlot(index).copy();
    }

    /** A worn-stack write is an equipment-sync packet. */
    public static void set(ItemStack host, int index, ItemStack module) {
        int n = count(host);
        if (index < 0 || index >= n) {
            return;
        }
        NonNullList<ItemStack> items = NonNullList.withSize(n, ItemStack.EMPTY);
        ItemContainerContents c = host.get(ArmorComponents.MODULES.get());
        if (c != null) {
            c.copyInto(items);
        }
        items.set(index, module);
        if (items.stream().allMatch(ItemStack::isEmpty)) {
            host.remove(ArmorComponents.MODULES.get());
        } else {
            host.set(ArmorComponents.MODULES.get(), ItemContainerContents.fromItems(items));
        }
    }

    /** Installed modules (component stacks: read only). */
    public static List<ItemStack> installed(ItemStack host) {
        ItemContainerContents c = host.get(ArmorComponents.MODULES.get());
        if (c == null) {
            return List.of();
        }
        List<ItemStack> out = new ArrayList<>(c.getSlots());
        for (ItemStack s : c.nonEmptyItems()) {
            out.add(s);
        }
        return out;
    }

    public static boolean fits(ItemStack host, int index, ItemStack module) {
        ResourceLocation kind = kind(host, index);
        if (kind == null || module.isEmpty()) {
            return false;
        }
        for (Fit f : FITS.values()) {
            if (f.fits(host, kind, module)) {
                return true;
            }
        }
        return false;
    }
}
