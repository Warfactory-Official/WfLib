package com.wf.wflib.spacesuit;

import com.wf.wflib.armor.api.ArmorStacks;
import com.wf.wflib.spacesuit.api.SpaceEnvironment;
import com.wf.wflib.spacesuit.api.SpaceSuit;
import com.wf.wflib.spacesuit.api.SpaceSuits;
import com.wf.wflib.spacesuit.api.event.BreathEvent;
import net.minecraft.core.component.DataComponentType;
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
        return second(player, env, stack, SpaceSuits.of(stack));
    }

    /** One second of {@code player}'s life in {@code env}, {@code stack} worn: what it breathes. */
    public static Breath second(ServerPlayer player, SpaceEnvironment env, ItemStack stack, @Nullable SpaceSuit suit) {
        if (player.hasInfiniteMaterials() || player.isSpectator() || !player.isAlive()) {
            return Breath.FREE;
        }
        if (env.flying(player) && !SpaceSuits.flies(stack, suit)) {
            env.stopFlying(player);
        }
        Breath breath = Breath.FREE;
        if (env.airless(player) && !NeoForge.EVENT_BUS.post(new BreathEvent(player)).supplied()) {
            if (suit != null && SpaceSuits.airLeft(stack, suit) > 0) {
                breath = Breath.SUIT;
                meter(player).air += 1 + LEAK * (1 - ArmorStacks.seal(stack));
            } else {
                breath = Breath.NONE;
            }
        }
        if (suit != null) {
            settle(player, stack, suit);
        }
        return breath;
    }

    /** The wearer's client's word, capped at full thrust for the time. */
    static void burned(ServerPlayer player, float seconds) {
        SpaceEnvironment env = SpaceSuits.environment();
        if (env != null && env.flying(player) && seconds > 0) {
            meter(player).fuel += Math.min(seconds, 1);
        }
    }

    private static Meter meter(ServerPlayer player) {
        return METERS.computeIfAbsent(player.getUUID(), id -> new Meter());
    }

    private static void settle(ServerPlayer player, ItemStack stack, SpaceSuit suit) {
        Meter m = METERS.get(player.getUUID());
        if (m == null || ++m.seconds < SAVED_EVERY) {
            return;
        }
        METERS.remove(player.getUUID());
        use(stack, SpaceSuits.AIR_USED.get(), m.air, suit.air());
        suit.thrusters().ifPresent(t -> use(stack, SpaceSuits.FUEL_USED.get(), m.fuel, t.fuel()));
    }

    private static void use(ItemStack stack, DataComponentType<Integer> used, double seconds, int most) {
        int more = (int) Math.ceil(seconds);
        if (more > 0) {
            stack.set(used, Math.min(most, stack.getOrDefault(used, 0) + more));
        }
    }
}
