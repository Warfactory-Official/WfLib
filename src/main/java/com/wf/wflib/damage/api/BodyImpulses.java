package com.wf.wflib.damage.api;

import com.wf.wflib.core.api.OrderedRegistry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Momentum handed to a player's body, whatever the damage. Posted on the victim's owner thread, before the hurt. */
public final class BodyImpulses {

    public interface Listener {
        /** @param impulse N s left in the body, at world point {@code at} */
        default void hit(ServerPlayer victim, Vec3 at, Vec3 impulse) {
        }

        /** @param push the blast's knockback, blocks/tick, cover and falloff included */
        default void blast(ServerPlayer victim, Vec3 push) {
        }

        /** @param at highest point of the ramming body on the victim; @param gained velocity it forces on them, m/s */
        default void ram(ServerPlayer victim, Vec3 at, Vec3 gained) {
        }
    }

    public static final OrderedRegistry<Listener> LISTENERS = OrderedRegistry.create("body impulses");

    private BodyImpulses() {
    }

    public static void hit(ServerPlayer victim, Vec3 at, Vec3 impulse) {
        for (Listener l : LISTENERS.values()) {
            l.hit(victim, at, impulse);
        }
    }

    public static void blast(ServerPlayer victim, Vec3 push) {
        for (Listener l : LISTENERS.values()) {
            l.blast(victim, push);
        }
    }

    public static void ram(ServerPlayer victim, Vec3 at, Vec3 gained) {
        for (Listener l : LISTENERS.values()) {
            l.ram(victim, at, gained);
        }
    }
}
