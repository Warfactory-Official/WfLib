package com.wf.wflib.spacesuit;

import com.wf.wflib.armor.api.ArmorStacks;
import com.wf.wflib.spacesuit.api.SpaceEnvironment;
import com.wf.wflib.spacesuit.api.SpaceSuit;
import com.wf.wflib.spacesuit.api.SpaceSuits;
import com.wf.wflib.spacesuit.api.SuitFeed;
import com.wf.wflib.spacesuit.api.SuitPack;
import com.wf.wflib.spacesuit.api.event.BreathEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Air, leaks, fuel; server. */
public final class SuitLife {
    public enum Breath {
        FREE, SUIT, NONE
    }

    private static final int SECOND = 20;
    private static final float CHOKING = 3;
    /** Air use of a suit at condition 0, x an intact one's. */
    private static final double LEAK = 60;
    /** Seconds; a component write on a worn stack = equipment sync to every watcher. */
    private static final int SAVED_EVERY = 5;

    private static final class Meter {
        double air;
        double fuel;
        int seconds;
    }

    private static final Map<UUID, Meter> METERS = new ConcurrentHashMap<>();

    private SuitLife() {
    }

    static void onTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer p && (p.tickCount + p.getId()) % SECOND == 0) {
            SpaceEnvironment env = SpaceSuits.environment();
            if (env != null && second(p, env) == Breath.NONE) {
                p.hurt(p.damageSources().source(SpaceSuits.NO_AIR), CHOKING);
            }
        }
    }

    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        METERS.remove(event.getEntity().getUUID());
    }

    private static Breath second(ServerPlayer player, SpaceEnvironment env) {
        ItemStack stack = SpaceSuits.worn(player);
        return second(player, env, stack, SpaceSuits.of(stack), SuitFeed.of(player));
    }

    /** One second of {@code player}'s life in {@code env}, {@code stack} and {@code pack} worn: what it breathes. */
    public static Breath second(ServerPlayer player, SpaceEnvironment env, ItemStack stack, @Nullable SpaceSuit suit,
                                @Nullable SuitFeed pack) {
        if (player.hasInfiniteMaterials() || player.isSpectator() || !player.isAlive()) {
            return Breath.FREE;
        }
        if (env.flying(player) && !SpaceSuits.flies(suit, pack)) {
            env.stopFlying(player);
        }
        Breath breath = Breath.FREE;
        if (env.airless(player) && !NeoForge.EVENT_BUS.post(new BreathEvent(player)).supplied()) {
            if (suit != null && (SpaceSuits.airLeft(stack, suit) > 0 || pack != null && pack.airSeconds() > 0)) {
                breath = Breath.SUIT;
                meter(player).air += 1 + LEAK * (1 - ArmorStacks.seal(stack));
            } else {
                breath = Breath.NONE;
            }
        }
        if (suit != null) {
            settle(player, stack, suit, pack);
        }
        return breath;
    }

    /** The wearer's client's word, capped at full thrust for the time. */
    static void burned(ServerPlayer player, float seconds) {
        burned(player, SpaceSuits.environment(), seconds);
    }

    public static void burned(ServerPlayer player, @Nullable SpaceEnvironment env, float seconds) {
        if (env != null && env.flying(player) && seconds > 0) {
            meter(player).fuel += Math.min(seconds, 1);
        }
    }

    private static Meter meter(ServerPlayer player) {
        return METERS.computeIfAbsent(player.getUUID(), id -> new Meter());
    }

    /** Thrust first, from the pack alone; then breath from the pack, which also refills the suit; the suit's own air last. */
    private static void settle(ServerPlayer player, ItemStack stack, SpaceSuit suit, @Nullable SuitFeed pack) {
        int used = stack.getOrDefault(SpaceSuits.AIR_USED.get(), 0);
        Meter m = used > 0 && pack != null ? meter(player) : METERS.get(player.getUUID());
        if (m == null || ++m.seconds < SAVED_EVERY) {
            return;
        }
        METERS.remove(player.getUUID());
        double missing = used + m.air;
        if (pack != null) {
            SuitPack.Supply s = pack.supply();
            int burned = (int) Math.ceil(m.fuel * s.burn());
            if (burned > 0) {
                pack.draw(s.fuel(), burned);
                pack.draw(s.air(), burned);
            }
            int wanted = (int) Math.ceil(missing * s.breath());
            missing = wanted == 0 ? 0 : missing * (1 - (double) pack.draw(s.air(), wanted) / wanted);
        }
        int now = Math.min(suit.air(), (int) Math.ceil(missing));
        if (now != used) {
            stack.set(SpaceSuits.AIR_USED.get(), now);
        }
    }
}
