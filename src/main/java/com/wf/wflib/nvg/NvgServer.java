package com.wf.wflib.nvg;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Unit;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import com.wf.wflib.armor.api.exo.ArmorBattery;
import com.wf.wflib.armor.api.exo.ExoConfig;
import com.wf.wflib.nvg.api.NvgBattery;
import com.wf.wflib.nvg.api.NvgComponents;
import com.wf.wflib.nvg.api.NvgState;
import com.wf.wflib.nvg.api.NvgWorn;

/**
 * Flip = hand reaches the mount, state toggles at {@link #SWAP_TICK}, hand returns by {@link #FLIP_TICKS}.
 * Power: battery drained only while down, prepaid in {@link #PREPAY_SECONDS} chunks (every debit of a worn stack is an
 * equipment-sync packet).
 */
public final class NvgServer {
    public static final int FLIP_TICKS = 12;
    public static final int SWAP_TICK = 6;

    public static final int PREPAY_SECONDS = 5;
    private static final double IR_DRAW = 1.5;
    private static final int TPS = 20;

    private static final Map<UUID, Integer> FLIPS = new HashMap<>();
    private static final Map<UUID, Prepaid> PREPAID = new HashMap<>();

    private static final class Prepaid {
        ItemStack battery = ItemStack.EMPTY;
        double budget;
    }

    private NvgServer() {
    }

    public static void act(ServerPlayer player, NvgActionPacket.Action action) {
        if (NvgWorn.nvg(player).isEmpty()) {
            return;
        }
        NvgState state = NvgWorn.state(player);
        switch (action) {
            case FLIP -> FLIPS.putIfAbsent(player.getUUID(), 0);
            case IR -> {
                NvgWorn.set(player, state.withIr(!state.ir()));
                player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(),
                        SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, 0.25f, 1.8f);
            }
            case GAIN_UP -> NvgWorn.set(player, state.stepGain(1));
            case GAIN_DOWN -> NvgWorn.set(player, state.stepGain(-1));
        }
    }

    public static boolean flipping(ServerPlayer player) {
        return FLIPS.containsKey(player.getUUID());
    }

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        flip(player);
        power(player);
    }

    private static void flip(ServerPlayer player) {
        Integer tick = FLIPS.get(player.getUUID());
        if (tick == null) {
            return;
        }
        tick++;
        if (tick == SWAP_TICK && !NvgWorn.nvg(player).isEmpty()) {
            NvgState state = NvgWorn.state(player);
            NvgWorn.set(player, state.withDown(!state.down()));
            player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(),
                    SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.35f, 1.6f);
        }
        if (tick >= FLIP_TICKS) {
            FLIPS.remove(player.getUUID());
        } else {
            FLIPS.put(player.getUUID(), tick);
        }
    }

    private static void power(ServerPlayer player) {
        ItemStack nvg = NvgWorn.nvg(player);
        if (nvg.isEmpty()) {
            return;
        }
        boolean powered = !ExoConfig.get().energyEnabled() || supply(player, nvg);
        if (powered != NvgWorn.powered(nvg)) {
            NvgWorn.edit(player, worn -> {
                if (powered) {
                    worn.set(NvgComponents.POWERED.get(), Unit.INSTANCE);
                } else {
                    worn.remove(NvgComponents.POWERED.get());
                }
            });
        }
    }

    private static boolean supply(ServerPlayer player, ItemStack nvg) {
        ItemStack battery = NvgBattery.get(nvg);
        if (battery.isEmpty()) {
            return false;
        }
        Prepaid prepaid = PREPAID.computeIfAbsent(player.getUUID(), u -> new Prepaid());
        if (!ItemStack.matches(prepaid.battery, battery)) {
            prepaid.battery = battery.copy();
            prepaid.budget = 0;
        }
        NvgState state = NvgWorn.state(nvg);
        double rate = NvgBattery.draw(nvg) * (state.ir() ? IR_DRAW : 1);
        if (prepaid.budget >= rate) {
            if (state.down()) {
                prepaid.budget -= rate;
            }
            return true;
        }
        if (!state.down()) {
            long fe = (long) Math.ceil(ExoConfig.get().toFe(rate / TPS));
            return ArmorBattery.extract(battery, fe, true) >= fe;
        }
        double paid = ArmorBattery.draw(battery, rate * PREPAY_SECONDS) ? rate * PREPAY_SECONDS * TPS
                : ArmorBattery.draw(battery, rate / TPS) ? rate : 0;
        if (paid == 0) {
            return false;
        }
        prepaid.battery = battery.copy();
        prepaid.budget += paid - rate;
        NvgWorn.edit(player, worn -> NvgBattery.set(worn, battery));
        return true;
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        FLIPS.remove(event.getEntity().getUUID());
        PREPAID.remove(event.getEntity().getUUID());
    }
}
