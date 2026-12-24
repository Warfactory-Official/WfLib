package com.wf.wflib.backpack.api;

import com.wf.wflib.backpack.BackpackPackets;
import com.wf.wflib.core.api.WFLib;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.ItemContainerContents;
import org.jetbrains.annotations.Nullable;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.capabilities.EntityCapability;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import com.wf.wflib.platform.ids.Ids;

/**
 * Worn container slot outside the equipment slots: attachment {@link #worn} (any living wearer), contents on the
 * stack (component {@link #contents}), owner's {@code InventoryMenu} group {@link #slots}, probe action {@link #open},
 * item capability {@link #handler} (null when none). Item: {@link BackpackItem} whose {@link BackpackItem#gear} is this.
 * {@link #source}: worn item, else a {@link GearHost} built-in (equipped armour, other worn gear).
 */
public enum WornGear {
    BACKPACK("backpack", Backpacks.MAX_SLOTS),
    /** Chest rig / plate carrier: also armour over the chest garment on the torso ({@code ArmorStacks#carrier}). */
    CARRIER("carrier", Backpacks.MAX_SLOTS),
    /** Face mask / respirator, drawn on the head bone. */
    MASK("mask", 4);

    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
            EquipmentSlot.FEET};

    public final String key;
    /** Owner's inventory menu slots of this gear; a source spec above => {@code IllegalStateException}. */
    public final int maxSlots;
    public final DeferredHolder<AttachmentType<?>, AttachmentType<ItemStack>> worn;
    public final DeferredHolder<DataComponentType<?>, DataComponentType<ItemContainerContents>> contents;
    public final ResourceLocation slots;
    public final ResourceLocation open;
    public final EntityCapability<IItemHandler, Void> handler;
    /** Not serialized. A map keyed by wearer would pin it: the container holds its owner. */
    public final DeferredHolder<AttachmentType<?>, AttachmentType<BackpackContainer>> store;

    WornGear(String key, int maxSlots) {
        this.key = key;
        this.maxSlots = maxSlots;
        this.worn = DeferredHolder.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, rl("worn_" + key));
        this.store = DeferredHolder.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, rl(key + "_store"));
        this.contents = DeferredHolder.create(Registries.DATA_COMPONENT_TYPE, rl(key + "_contents"));
        this.slots = rl(key);
        this.open = rl(key + "_open");
        this.handler = EntityCapability.createVoid(rl(key), IItemHandler.class);
    }

    private static ResourceLocation rl(String path) {
        return Ids.of(WFLib.MODID, path);
    }

    public ItemStack worn(LivingEntity wearer) {
        return wearer.getData(worn);
    }

    /** Worn item, else first host (equipped armour, then other worn gear) with this built in; EMPTY = none. */
    public ItemStack source(LivingEntity wearer) {
        ItemStack own = worn(wearer);
        if (!own.isEmpty()) {
            return own;
        }
        for (ItemStack host : hosts(wearer)) {
            if (host.getItem() instanceof GearHost h && h.builtIn(this) != null) {
                return host;
            }
        }
        return ItemStack.EMPTY;
    }

    /** Slots of {@code stack} as this gear; null = none. */
    @Nullable
    public BackpackSpec spec(ItemStack stack) {
        if (fits(stack)) {
            return ((BackpackItem) stack.getItem()).spec();
        }
        return stack.getItem() instanceof GearHost h ? h.builtIn(this) : null;
    }

    /** Equipped armour + other worn gear that refuses separate gear of this kind; EMPTY = none. */
    public ItemStack blocker(LivingEntity wearer) {
        for (ItemStack host : hosts(wearer)) {
            if (host.getItem() instanceof GearHost h && h.blocks(this)) {
                return host;
            }
        }
        return ItemStack.EMPTY;
    }

    /**
     * {@code incoming} (armour into {@code replacing}; null = worn gear) refuses this gear while it is present: worn, or
     * built into another piece.
     */
    public boolean refusedBy(LivingEntity wearer, ItemStack incoming, @Nullable EquipmentSlot replacing) {
        if (!(incoming.getItem() instanceof GearHost h) || !h.blocks(this)) {
            return false;
        }
        if (!worn(wearer).isEmpty()) {
            return true;
        }
        for (EquipmentSlot s : ARMOR) {
            if (s != replacing && wearer.getItemBySlot(s).getItem() instanceof GearHost o && o.builtIn(this) != null) {
                return true;
            }
        }
        for (WornGear g : values()) {
            ItemStack other = g.worn(wearer);
            if (g != this && other != incoming && other.getItem() instanceof GearHost o && o.builtIn(this) != null) {
                return true;
            }
        }
        return false;
    }

    /** Refusing piece for wearing {@code incoming} as this gear; EMPTY = fits. */
    public ItemStack clash(LivingEntity wearer, ItemStack incoming) {
        ItemStack blocker = blocker(wearer);
        if (!blocker.isEmpty()) {
            return blocker;
        }
        for (WornGear g : values()) {
            if (g != this && g.refusedBy(wearer, incoming, null)) {
                return g.source(wearer);
            }
        }
        return ItemStack.EMPTY;
    }

    private List<ItemStack> hosts(LivingEntity wearer) {
        List<ItemStack> out = new ArrayList<>(ARMOR.length + 1);
        for (EquipmentSlot s : ARMOR) {
            out.add(wearer.getItemBySlot(s));
        }
        for (WornGear g : values()) {
            if (g != this) {
                out.add(g.worn(wearer));
            }
        }
        return out;
    }

    public NonNullList<ItemStack> contents(ItemStack stack) {
        NonNullList<ItemStack> items = NonNullList.withSize(Backpacks.MAX_SLOTS, ItemStack.EMPTY);
        ItemContainerContents c = stack.get(contents.get());
        if (c != null) {
            c.copyInto(items);
        }
        return items;
    }

    public int used(ItemStack stack) {
        ItemContainerContents c = stack.get(contents.get());
        return c == null ? 0 : (int) c.nonEmptyStream().count();
    }

    /** Contents mass, before {@link BackpackSpec#contentWeight}. */
    public double loadKg(ItemStack stack) {
        ItemContainerContents c = stack.get(contents.get());
        return c == null ? 0 : c.nonEmptyStream().mapToDouble(Backpacks.WEIGHER.get()).sum();
    }

    public BackpackContainer container(LivingEntity wearer) {
        return wearer.getData(store);
    }

    /** {@code stack} is gear of this kind. */
    public boolean fits(ItemStack stack) {
        return stack.getItem() instanceof BackpackItem item && item.gear() == this;
    }

    /** Server side. */
    public void setWorn(LivingEntity wearer, ItemStack stack) {
        wearer.setData(worn, stack);
        if (wearer instanceof ServerPlayer sp) {
            sp.containerMenu.broadcastChanges();
        }
        sync(wearer);
    }

    /** Owner (player): full stack; trackers: contents stripped. */
    public void sync(LivingEntity wearer) {
        if (wearer.level().isClientSide) {
            return;
        }
        ItemStack stack = worn(wearer);
        if (wearer instanceof ServerPlayer sp) {
            PacketDistributor.sendToPlayer(sp, new BackpackPackets.Worn(sp.getId(), this, stack.copy()));
        }
        PacketDistributor.sendToPlayersTrackingEntity(wearer,
                new BackpackPackets.Worn(wearer.getId(), this, Backpacks.shown(stack)));
    }
}
