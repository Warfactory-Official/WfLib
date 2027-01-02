package com.wf.wflib.carry;

import com.wf.wflib.carry.api.Carry;
import com.wf.wflib.carry.api.Shoulder;
import com.wf.wflib.ragdoll.api.Ragdolls;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.item.ItemExpireEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.network.PacketDistributor;

/** Carry restrictions and sync listeners. */
final class CarryServer {
    private CarryServer() {
    }

    private static final Map<UUID, Integer> LOCKED_SLOT = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> SYNCED_GUN = new ConcurrentHashMap<>();
    private static final int GUN_SYNC_TICKS = 5;

    /** Arms the carried kit when permitted; gun held => hotbar slot locked, gun state re-synced when it changes. */
    private static void shoulder(ServerPlayer player) {
        if (Shoulder.PERMIT.get().test(player) && Shoulder.arm(player)) {
            Carry.sync(player);
        }
        ItemStack gun = Shoulder.gun(player);
        if (gun.isEmpty()) {
            LOCKED_SLOT.remove(player.getUUID());
            SYNCED_GUN.remove(player.getUUID());
            return;
        }
        int locked = LOCKED_SLOT.computeIfAbsent(player.getUUID(), u -> player.getInventory().selected);
        if (player.getInventory().selected != locked) {
            player.getInventory().selected = locked;
            player.connection.send(new ClientboundSetCarriedItemPacket(locked));
        }
        if (player.tickCount % GUN_SYNC_TICKS == 0) {
            int hash = ItemStack.hashItemAndComponents(gun);
            Integer last = SYNCED_GUN.put(player.getUUID(), hash);
            if (last != null && last != hash) {
                Carry.sync(player);
            }
        }
    }

    /** Dropped carriables never despawn: set on every join, so load-from-disk and every drop path are covered. */
    static void onItemJoin(EntityJoinLevelEvent e) {
        if (e.getEntity() instanceof ItemEntity item && !e.getLevel().isClientSide
                && item.getItem().is(Carry.CARRIABLE)) {
            item.setUnlimitedLifetime();
        }
    }

    /** Backstop for an entity whose lifespan was reset after join. Pickup delay left => {@code /give}'s display copy: expires, else a dupe. */
    static void onItemExpire(ItemExpireEvent e) {
        if (e.getEntity().getItem().is(Carry.CARRIABLE) && !e.getEntity().hasPickUpDelay()) {
            e.setExtraLife(6000);
        }
    }

    static void onTick(PlayerTickEvent.Pre e) {
        Player player = e.getEntity();
        if (player.level().isClientSide) {
            return;
        }
        if ((!Carry.carried(player).isEmpty() || Carry.body(player) >= 0) && !Carry.carrying(player)
                && player instanceof ServerPlayer sp) {
            Carry.release(sp);
            return;
        }
        if (Carry.body(player) >= 0 && player instanceof ServerPlayer sp
                && !(sp.level().getEntity(Carry.body(sp)) instanceof LivingEntity body && Ragdolls.carrier(body) == sp)) {
            Carry.setBody(sp, -1);
        }
        if (!Carry.exempt(player) && player instanceof ServerPlayer sp) {
            carryOnly(sp);
        }
        Carry.refresh(player);
        if (Carry.carrying(player)) {
            player.setSprinting(false);
            if (player instanceof ServerPlayer sp) {
                shoulder(sp);
            }
        } else {
            LOCKED_SLOT.remove(player.getUUID());
            SYNCED_GUN.remove(player.getUUID());
        }
    }

    /** {@link Carry#CARRY_ONLY} out of the inventory: free hands => carried, else dropped. */
    private static void carryOnly(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty() || !stack.is(Carry.CARRY_ONLY) || worn(inventory, i)) {
                continue;
            }
            Carry.take(player, stack);
            if (!stack.isEmpty()) {
                player.drop(inventory.removeItemNoUpdate(i), false, true);
            }
            inventory.setChanged();
        }
    }

    private static boolean worn(Inventory inventory, int slot) {
        int armor = slot - inventory.items.size();
        return armor >= 0 && armor < inventory.armor.size();
    }

    static void onAttack(AttackEntityEvent e) {
        if (Carry.carrying(e.getEntity())) {
            e.setCanceled(true);
        }
    }

    static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock e) {
        if (Carry.carrying(e.getEntity())) {
            e.setCanceled(true);
        }
    }

    static void onBreak(BlockEvent.BreakEvent e) {
        if (Carry.carrying(e.getPlayer())) {
            e.setCanceled(true);
        }
    }

    static void onRightClickItem(PlayerInteractEvent.RightClickItem e) {
        if (Carry.carrying(e.getEntity())) {
            e.setCancellationResult(InteractionResult.FAIL);
            e.setCanceled(true);
        }
    }

    static void onEntityInteract(PlayerInteractEvent.EntityInteract e) {
        if (Carry.carrying(e.getEntity()) && !e.getItemStack().isEmpty()) {
            e.setCancellationResult(InteractionResult.FAIL);
            e.setCanceled(true);
        }
    }

    /** Block use stays; the hotbar item never fires. Storage: server deposits, vanilla screen suppressed. */
    static void onRightClickBlock(PlayerInteractEvent.RightClickBlock e) {
        Player player = e.getEntity();
        if (!Carry.carrying(player)) {
            return;
        }
        e.setUseItem(TriState.FALSE);
        if (e.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        BlockPos pos = e.getPos();
        IItemHandler storage = e.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, pos, e.getFace());
        if (storage == null || Carry.carried(player).isEmpty()) {
            return;
        }
        if (player instanceof ServerPlayer sp) {
            deposit(sp, storage);
        }
        e.setCancellationResult(InteractionResult.SUCCESS);
        e.setCanceled(true);
    }

    static void deposit(ServerPlayer player, IItemHandler storage) {
        Shoulder.stash(player);
        ItemStack stack = Carry.carried(player);
        ItemStack left = ItemHandlerHelper.insertItem(storage, stack.copy(), false);
        if (left.getCount() == stack.getCount()) {
            player.displayClientMessage(Component.translatable("wflib.carry.no_room"), true);
            return;
        }
        Carry.set(player, left);
    }

    static void onPickup(ItemEntityPickupEvent.Pre e) {
        if (Carry.carrying(e.getPlayer())
                || e.getItemEntity().getItem().is(Carry.CARRY_ONLY) && !Carry.exempt(e.getPlayer()) && !Carry.lifting()) {
            e.setCanPickup(TriState.FALSE);
        }
    }

    static void onMount(EntityMountEvent e) {
        if (e.isMounting() && e.getEntityMounting() instanceof Player p && Carry.carrying(p)) {
            e.setCanceled(true);
        }
    }

    static void onDrops(LivingDropsEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer player)
                || player.level().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) {
            return;
        }
        Shoulder.stash(player);
        ItemStack stack = Carry.carried(player);
        if (!stack.isEmpty()) {
            e.getDrops().add(new ItemEntity(player.level(), player.getX(), player.getEyeY() - 0.3, player.getZ(),
                    stack.copy()));
            player.setData(Carry.CARRIED, ItemStack.EMPTY);
        }
    }

    static void onStartTracking(PlayerEvent.StartTracking e) {
        if (e.getTarget() instanceof ServerPlayer target && e.getEntity() instanceof ServerPlayer viewer) {
            PacketDistributor.sendToPlayer(viewer, CarryPackets.Carried.of(target));
        }
    }
}
