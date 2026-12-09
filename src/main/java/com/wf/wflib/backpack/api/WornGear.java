package com.wf.wflib.backpack.api;

import com.wf.wflib.backpack.BackpackPackets;
import com.wf.wflib.core.api.WFLib;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.capabilities.EntityCapability;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Worn container slot outside the equipment slots: player attachment {@link #worn}, contents on the stack
 * ({@link Backpacks#CONTENTS}), owner's {@code InventoryMenu} group {@link #slots}, probe action {@link #open}, item
 * capability {@link #handler} (null when none worn). Item: {@link BackpackItem} whose {@link BackpackItem#gear} is this.
 */
public enum WornGear {
    BACKPACK("backpack"),
    /** Chest rig / plate carrier: also armour over the chest garment on the torso ({@code ArmorStacks#carrier}). */
    CARRIER("carrier");

    public final String key;
    public final DeferredHolder<AttachmentType<?>, AttachmentType<ItemStack>> worn;
    public final ResourceLocation slots;
    public final ResourceLocation open;
    public final EntityCapability<IItemHandler, Void> handler;
    private final Map<Player, BackpackContainer> containers = new WeakHashMap<>();

    WornGear(String key) {
        this.key = key;
        this.worn = DeferredHolder.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, rl("worn_" + key));
        this.slots = rl(key);
        this.open = rl(key + "_open");
        this.handler = EntityCapability.createVoid(rl(key), IItemHandler.class);
    }

    private static ResourceLocation rl(String path) {
        return ResourceLocation.fromNamespaceAndPath(WFLib.MODID, path);
    }

    public ItemStack worn(Player player) {
        return player.getData(worn);
    }

    public BackpackContainer container(Player player) {
        synchronized (containers) {
            return containers.computeIfAbsent(player, p -> new BackpackContainer(p, this));
        }
    }

    /** {@code stack} is gear of this kind. */
    public boolean fits(ItemStack stack) {
        return stack.getItem() instanceof BackpackItem item && item.gear() == this;
    }

    public void setWorn(ServerPlayer player, ItemStack stack) {
        player.setData(worn, stack);
        player.containerMenu.broadcastChanges();
        sync(player);
    }

    /** Owner: full stack; trackers: contents stripped. */
    public void sync(Player player) {
        if (!(player instanceof ServerPlayer sp)) {
            return;
        }
        ItemStack stack = worn(sp);
        PacketDistributor.sendToPlayer(sp, new BackpackPackets.Worn(sp.getId(), this, stack.copy()));
        PacketDistributor.sendToPlayersTrackingEntity(sp, new BackpackPackets.Worn(sp.getId(), this, Backpacks.shown(stack)));
    }
}
