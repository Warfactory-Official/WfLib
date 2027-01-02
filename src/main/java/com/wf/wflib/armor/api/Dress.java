package com.wf.wflib.armor.api;

import com.wf.wflib.armor.ArmorConfig;
import com.wf.wflib.carry.api.Carry;
import com.wf.wflib.compat.api.WarforgeCompat;
import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.ragdoll.api.Ragdolls;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * Equipping and removing authored armour. A piece the wearer may not handle ({@link #selfAllowed}) changes hands
 * only through the probe: another player ({@link #PUT_ON}, {@link #TAKE_OFF}) or an armour stand
 * ({@link #TO_STAND}, {@link #FROM_STAND}; a carried piece gets there with {@link #ONTO_STAND}). Dispensers throw it
 * out. Another player also needs {@link #mayHandle}. Creative bypasses; commands are not gated.
 *
 * <p>The {@code can*} and {@code *Slot} checks hold on both sides; {@link #mayHandle} is known to the server only.
 */
public final class Dress {
    public static final ResourceLocation PUT_ON = ArmorPreset.rl("dress_put_on");
    public static final ResourceLocation TAKE_OFF = ArmorPreset.rl("dress_take_off");
    public static final ResourceLocation TO_STAND = ArmorPreset.rl("dress_to_stand");

    public static final ResourceLocation FROM_STAND = ArmorPreset.rl("dress_from_stand");
    public static final ResourceLocation ONTO_STAND = ArmorPreset.rl("dress_onto_stand");

    /** Test override of the faction lookup; null = WarForge. */
    @Nullable
    private static volatile UnaryOperator<UUID> factions;

    /** Indexed by probe action {@code arg}. */
    public static final EquipmentSlot[] SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private Dress() {
    }

    /** Test seam: player id to faction id, null = none; null argument restores WarForge. */
    public static void overrideFactions(@Nullable UnaryOperator<UUID> lookup) {
        factions = lookup;
    }

    /** Nobody puts this piece on or takes it off alone. */
    public static boolean needsHelp(ItemStack stack) {
        return stack.getItem() instanceof ArmorPieceItem piece
                && !(piece.preset().selfDress() && ArmorConfig.get().selfDress());
    }

    /** {@code stack} in or for {@code wearer}'s own hands. */
    public static boolean selfAllowed(Player wearer, ItemStack stack) {
        return wearer.isCreative() || !needsHelp(stack);
    }

    /**
     * Server: whether {@code helper} may dress or strip {@code wearer}. Awake with a faction: members of that faction
     * only, allies excluded. No faction, unconscious or dead: anybody.
     */
    public static boolean mayHandle(Player helper, ServerPlayer wearer) {
        if (helper.isCreative() || !wearer.isAlive() || WFSystems.enabled("ragdoll") && Ragdolls.downed(wearer)) {
            return true;
        }
        UUID faction = faction(wearer);
        return faction == null || faction.equals(faction(helper));
    }

    @Nullable
    private static UUID faction(Player player) {
        UnaryOperator<UUID> lookup = factions;
        return lookup != null ? lookup.apply(player.getUUID()) : WarforgeCompat.factionOfPlayer(player.getUUID());
    }

    /** What {@code helper} can put on somebody: the load in both hands, else the main hand. */
    public static ItemStack offered(Player helper) {
        return WFSystems.enabled("carry") && Carry.carrying(helper) ? Carry.carried(helper) : helper.getMainHandItem();
    }

    public static boolean assisted(Player wearer, ItemStack stack) {
        return !selfAllowed(wearer, stack);
    }

    /** Slot for what {@code helper} offers, if it can go on {@code target} now. */
    @Nullable
    public static EquipmentSlot putOnSlot(Player helper, Player target) {
        ItemStack held = offered(helper);
        if (target == helper || !(held.getItem() instanceof ArmorPieceItem piece) || selfAllowed(target, held)) {
            return null;
        }
        EquipmentSlot slot = piece.getEquipmentSlot();
        return target.getItemBySlot(slot).isEmpty() && !ArmorStacks.blocked(target, slot, held) ? slot : null;
    }

    public static boolean canTakeOff(Player helper, Player target, EquipmentSlot slot) {
        return target != helper && assisted(target, target.getItemBySlot(slot));
    }

    public static boolean canToStand(Player wearer, ArmorStand stand, EquipmentSlot slot) {
        return assisted(wearer, wearer.getItemBySlot(slot)) && stand.getItemBySlot(slot).isEmpty();
    }

    /** {@code stand}'s piece onto {@code wearer}. */
    public static boolean canFromStand(Player wearer, ArmorStand stand, EquipmentSlot slot) {
        ItemStack piece = stand.getItemBySlot(slot);
        return assisted(wearer, piece) && wearer.getItemBySlot(slot).isEmpty()
                && !ArmorStacks.blocked(wearer, slot, piece);
    }

    /** Slot for the piece {@code player} carries in both hands, if {@code stand} can take it. */
    @Nullable
    public static EquipmentSlot ontoStandSlot(Player player, ArmorStand stand) {
        if (!WFSystems.enabled("carry") || !Carry.carrying(player)
                || !(Carry.carried(player).getItem() instanceof ArmorPieceItem piece)) {
            return null;
        }
        EquipmentSlot slot = piece.getEquipmentSlot();
        return stand.getItemBySlot(slot).isEmpty() && !ArmorStacks.blocked(stand, slot, Carry.carried(player))
                ? slot : null;
    }

    public static void putOn(ServerPlayer helper, ServerPlayer target) {
        EquipmentSlot slot = putOnSlot(helper, target);
        if (slot != null && mayHandle(helper, target)) {
            target.setItemSlot(slot, takeOffered(helper));
        }
    }

    public static void takeOff(ServerPlayer helper, ServerPlayer target, EquipmentSlot slot) {
        if (canTakeOff(helper, target, slot) && mayHandle(helper, target)) {
            give(helper, target.getItemBySlot(slot).copy());
            target.setItemSlot(slot, ItemStack.EMPTY);
        }
    }

    public static void toStand(ServerPlayer wearer, ArmorStand stand, EquipmentSlot slot) {
        if (canToStand(wearer, stand, slot)) {
            stand.setItemSlot(slot, wearer.getItemBySlot(slot).copy());
            wearer.setItemSlot(slot, ItemStack.EMPTY);
        }
    }

    public static void fromStand(ServerPlayer wearer, ArmorStand stand, EquipmentSlot slot) {
        if (canFromStand(wearer, stand, slot)) {
            wearer.setItemSlot(slot, stand.getItemBySlot(slot).copy());
            stand.setItemSlot(slot, ItemStack.EMPTY);
        }
    }

    public static void ontoStand(ServerPlayer player, ArmorStand stand) {
        EquipmentSlot slot = ontoStandSlot(player, stand);
        if (slot != null) {
            stand.setItemSlot(slot, takeOffered(player));
        }
    }

    private static ItemStack takeOffered(ServerPlayer from) {
        if (!WFSystems.enabled("carry") || !Carry.carrying(from)) {
            return from.getMainHandItem().split(1);
        }
        ItemStack rest = Carry.carried(from).copy();
        ItemStack piece = rest.split(1);
        Carry.set(from, rest);
        return piece;
    }

    /** Carry-only pieces go into free hands, else on the floor; the rest into the inventory. */
    private static void give(ServerPlayer to, ItemStack stack) {
        if (WFSystems.enabled("carry") && Carry.carryOnly(stack) && !Carry.exempt(to)) {
            if (!Carry.take(to, stack)) {
                to.drop(stack, false);
            }
            return;
        }
        if (!to.getInventory().add(stack)) {
            to.drop(stack, false);
        }
    }

    public static void refuse(ServerPlayer to, String why) {
        to.displayClientMessage(Component.translatable("wflib.dress.no_" + why), true);
    }
}
