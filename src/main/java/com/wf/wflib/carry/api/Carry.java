package com.wf.wflib.carry.api;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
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
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import com.wf.wflib.carry.CarryPackets;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.ragdoll.api.Ragdolls;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import com.wf.wflib.platform.ids.Ids;

/**
 * Open carry of one {@link #CARRIABLE} item in both hands: player attachment {@link #CARRIED}, no inventory slot; or of
 * a ragdoll body over the shoulder ({@link #BODY}, ragdoll system): same restrictions, slower walk.
 * While {@link #carrying}: no attack, jump, sprint, held-item use, pickup, mounting or inventory screen; blocks still
 * usable; storage blocks take the item instead of opening. Creative / spectator exempt (stack handed back).
 * {@link #CARRY_ONLY}: never in a non-exempt inventory (vanilla pickup refused; slot stack -> carry, else dropped);
 * worn armour stays on.
 * Weight counted through wfweight inventory source (compat.wfweight.CarryWeight).
 */
public final class Carry {
    public static final TagKey<Item> CARRIABLE = TagKey.create(Registries.ITEM,
            Ids.of(WFLib.MODID, "carriable"));
    /** Subset of {@link #CARRIABLE} (the carriable tag includes it). */
    public static final TagKey<Item> CARRY_ONLY = TagKey.create(Registries.ITEM,
            Ids.of(WFLib.MODID, "carry_only"));
    /** Reach for picking a dropped item up. */
    public static final double REACH = 4;
    /** Reach for lifting a body, eye to its box. */
    public static final double BODY_REACH = 2.5;

    /** Registered by {@code CarrySystem}. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<ItemStack>> CARRIED = DeferredHolder.create(
            NeoForgeRegistries.Keys.ATTACHMENT_TYPES, Ids.of(WFLib.MODID, "carried"));

    /** Carried body's entity id, -1 none. Not saved: the hold ends with the session. Registered by {@code CarrySystem}. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Integer>> BODY = DeferredHolder.create(
            NeoForgeRegistries.Keys.ATTACHMENT_TYPES, Ids.of(WFLib.MODID, "carried_body"));

    private static final ResourceLocation NO_JUMP = Ids.of(WFLib.MODID, "carry_no_jump");
    private static final ResourceLocation BODY_SLOW = Ids.of(WFLib.MODID, "carry_body_slow");
    private static final double BODY_SPEED = -0.3;

    /** Set while {@link #pickup} fires the pickup event: the carry-only refusal of vanilla pickup does not apply to lifting. */
    private static final ThreadLocal<Boolean> LIFTING = ThreadLocal.withInitial(() -> false);

    private Carry() {
    }

    public static boolean lifting() {
        return LIFTING.get();
    }

    public static ItemStack carried(Player player) {
        return player.getData(CARRIED);
    }

    public static int body(Player player) {
        return player.getData(BODY);
    }

    /** Player carrying {@code body}, else null. Both sides. */
    public static @Nullable Player carrierOf(Entity body) {
        for (Player p : body.level().players()) {
            if (body(p) == body.getId()) {
                return p;
            }
        }
        return null;
    }

    /** Restrictions apply: stack or body held and player not exempt. */
    public static boolean carrying(Player player) {
        return (!carried(player).isEmpty() || body(player) >= 0) && !exempt(player);
    }

    public static boolean exempt(Player player) {
        return player.isCreative() || player.isSpectator();
    }

    // ------------------------------------------------------------------ state changes (server)

    /** {@code entity < 0} or none in reach => main hand. Ragdoll body => over the shoulder. */
    public static void pickup(ServerPlayer player, int entity) {
        if (!carried(player).isEmpty() || body(player) >= 0 || exempt(player) || !player.isAlive() || player.isPassenger()) {
            return;
        }
        if (entity >= 0 && player.level().getEntity(entity) instanceof LivingEntity body) {
            if (WFSystems.enabled("ragdoll") && body.getBoundingBox().inflate(0.3).distanceToSqr(player.getEyePosition())
                    <= BODY_REACH * BODY_REACH && Ragdolls.carry(body, player)) {
                setBody(player, body.getId());
            }
            return;
        }
        if (entity >= 0) {
            if (!(player.level().getEntity(entity) instanceof ItemEntity item) || item.isRemoved()
                    || !item.getItem().is(CARRIABLE)
                    || item.getBoundingBox().inflate(0.5).distanceToSqr(player.getEyePosition()) > REACH * REACH) {
                return;
            }
            TriState allowed;
            LIFTING.set(true);
            try {
                allowed = EventHooks.fireItemPickupPre(item, player).canPickup();
            } finally {
                LIFTING.set(false);
            }
            if (allowed.isFalse() || allowed.isDefault() && item.getTarget() != null && !item.getTarget().equals(player.getUUID())) {
                return;
            }
            ItemStack taken = item.getItem().split(1);
            if (item.getItem().isEmpty()) {
                item.discard();
            }
            set(player, taken);
            return;
        }
        ItemStack held = player.getMainHandItem();
        if (!held.is(CARRIABLE)) {
            player.displayClientMessage(Component.translatable("wflib.carry.nothing"), true);
            return;
        }
        set(player, held.split(1));
    }

    public static void drop(ServerPlayer player) {
        if (body(player) >= 0) {
            letGo(player);
            return;
        }
        Shoulder.stash(player);
        ItemStack stack = carried(player);
        if (stack.isEmpty() || !carrying(player)) {
            return;
        }
        set(player, ItemStack.EMPTY);
        player.drop(stack, false, true);
    }

    public static void set(ServerPlayer player, ItemStack stack) {
        Shoulder.stash(player);
        player.setData(CARRIED, stack);
        refresh(player);
        sync(player);
    }

    public static boolean carryOnly(ItemStack stack) {
        return stack.is(CARRY_ONLY);
    }

    /** One of {@code stack} into free hands. False: hands full, riding, dead or exempt. */
    public static boolean take(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty() || !carried(player).isEmpty() || body(player) >= 0 || exempt(player) || !player.isAlive()
                || player.isPassenger()) {
            return false;
        }
        set(player, stack.split(1));
        return true;
    }

    /** Body dropped where it hangs. */
    public static void letGo(ServerPlayer player) {
        if (player.level().getEntity(body(player)) instanceof LivingEntity body && Ragdolls.carrier(body) == player) {
            Ragdolls.carry(body, null);
        }
        setBody(player, -1);
    }

    /** Server mirror of the ragdoll's hold; {@link #letGo} to end one. */
    public static void setBody(ServerPlayer player, int body) {
        player.setData(BODY, body);
        refresh(player);
        sync(player);
    }

    /** Exempt player holding a stack: inventory, else floor; a body is let go. */
    public static void release(ServerPlayer player) {
        if (body(player) >= 0) {
            letGo(player);
        }
        Shoulder.stash(player);
        ItemStack stack = carried(player);
        if (stack.isEmpty()) {
            return;
        }
        set(player, ItemStack.EMPTY);
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

    /** Jump power 0 while carrying (vanilla skips the jump at <= 1e-5); a body also slows the walk. */
    public static void refresh(Player player) {
        boolean want = carrying(player);
        modifier(player.getAttribute(Attributes.JUMP_STRENGTH), NO_JUMP, -1, want);
        modifier(player.getAttribute(Attributes.MOVEMENT_SPEED), BODY_SLOW, BODY_SPEED, want && body(player) >= 0);
    }

    private static void modifier(@Nullable AttributeInstance attribute, ResourceLocation id, double amount, boolean want) {
        if (attribute == null || want == attribute.hasModifier(id)) {
            return;
        }
        if (want) {
            attribute.addTransientModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        } else {
            attribute.removeModifier(id);
        }
    }

    public static void sync(Player player) {
        if (!(player instanceof ServerPlayer sp)) {
            return;
        }
        CarryPackets.Carried packet = CarryPackets.Carried.of(sp);
        PacketDistributor.sendToPlayer(sp, packet);
        PacketDistributor.sendToPlayersTrackingEntity(sp, packet);
    }
}
