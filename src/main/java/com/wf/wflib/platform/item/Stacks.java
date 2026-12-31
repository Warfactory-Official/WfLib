package com.wf.wflib.platform.item;

import com.wf.wflib.platform.threading.AnyThread;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

@AnyThread
public final class Stacks {
    private Stacks() {
    }

    public static ItemStack of(Item item) {
        return new ItemStack(item);
    }

    /** Item and components; count ignored. */
    public static boolean same(ItemStack a, ItemStack b) {
        return ItemStack.isSameItemSameComponents(a, b);
    }

    public static boolean is(ItemStack stack, TagKey<Item> tag) {
        return stack.is(tag);
    }
}
