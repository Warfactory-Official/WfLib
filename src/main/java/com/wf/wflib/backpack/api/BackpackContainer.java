package com.wf.wflib.backpack.api;

import net.minecraft.core.NonNullList;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import org.jetbrains.annotations.Nullable;

/** Live view of {@code owner}'s {@link WornGear#source}; reloads when the source stack is replaced, writes back on change. */
public final class BackpackContainer implements Container {
    private final LivingEntity owner;
    private final WornGear gear;
    private ItemStack bound = ItemStack.EMPTY;
    private NonNullList<ItemStack> items = NonNullList.withSize(Backpacks.MAX_SLOTS, ItemStack.EMPTY);

    public BackpackContainer(LivingEntity owner, WornGear gear) {
        this.owner = owner;
        this.gear = gear;
    }

    public LivingEntity owner() {
        return owner;
    }

    public WornGear gear() {
        return gear;
    }

    /** Source stack (worn gear or built-in host), or EMPTY. */
    public ItemStack bound() {
        bind();
        return bound;
    }

    /** Source's spec; null if none. */
    @Nullable
    public BackpackSpec spec() {
        return gear.spec(bound());
    }

    /** Slots of the source; 0 if none. */
    public int slots() {
        BackpackSpec spec = spec();
        if (spec == null) {
            return 0;
        }
        if (spec.slots() > gear.maxSlots) {
            throw new IllegalStateException(gear.key + " " + bound + ": " + spec.slots() + " slots > " + gear.maxSlots);
        }
        return spec.slots();
    }

    private void bind() {
        ItemStack source = gear.source(owner);
        if (source != bound) {
            bound = source;
            items = gear.contents(source);
        }
    }

    @Override
    public int getContainerSize() {
        return Backpacks.MAX_SLOTS;
    }

    @Override
    public boolean isEmpty() {
        bind();
        return items.stream().allMatch(ItemStack::isEmpty);
    }

    @Override
    public ItemStack getItem(int slot) {
        bind();
        return items.get(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int count) {
        bind();
        ItemStack out = ContainerHelper.removeItem(items, slot, count);
        setChanged();
        return out;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        bind();
        ItemStack out = ContainerHelper.takeItem(items, slot);
        setChanged();
        return out;
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        bind();
        items.set(slot, stack);
        setChanged();
    }

    @Override
    public void setChanged() {
        if (!bound.isEmpty()) {
            bound.set(gear.contents.get(), ItemContainerContents.fromItems(items));
        }
    }

    /** No nested gear; {@link BackpackSpec.Pouch} filter; {@link BackpackSpec.Limit}s; load cap leaves room for at least one. */
    public boolean canPlace(int slot, ItemStack stack) {
        if (slot >= slots() || stack.getItem() instanceof BackpackItem) {
            return false;
        }
        BackpackSpec spec = gear.spec(bound);
        BackpackSpec.Pouch pouch = spec.pouchAt(slot);
        if (pouch != null && !pouch.accepts().test(stack)) {
            return false;
        }
        for (BackpackSpec.Limit limit : spec.limits()) {
            if (limit.matches().test(stack)) {
                int held = 0;
                for (int i = 0; i < spec.slots(); i++) {
                    held += i != slot && limit.matches().test(items.get(i)) ? 1 : 0;
                }
                if (held >= limit.max()) {
                    return false;
                }
            }
        }
        return room(slot, stack, stack.getMaxStackSize()) > 0;
    }

    /** Units of {@code stack} slot {@code slot} may hold under the load cap (its current stack excluded), {@code <= cap}. */
    public int room(int slot, ItemStack stack, int cap) {
        BackpackSpec spec = spec();
        if (spec == null || spec.maxLoadKg() <= 0) {
            return cap;
        }
        double unit = Backpacks.WEIGHER.get().applyAsDouble(stack.copyWithCount(1));
        if (unit <= 0) {
            return cap;
        }
        double free = spec.maxLoadKg() - gear.loadKg(bound) + Backpacks.WEIGHER.get().applyAsDouble(items.get(slot));
        return (int) Math.max(0, Math.min(cap, Math.floor(free / unit + 1e-9)));
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return canPlace(slot, stack);
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }

    @Override
    public void clearContent() {
        bind();
        items.clear();
        setChanged();
    }
}
