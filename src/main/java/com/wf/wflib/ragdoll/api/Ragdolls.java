package com.wf.wflib.ragdoll.api;

import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.platform.world.Actors;
import com.wf.wflib.ragdoll.RagdollServer;
import com.wf.wflib.ragdoll.RagdollStore;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import com.wf.wflib.ragdoll.api.sim.Skeleton;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Server-simulated player ragdoll; bodies = the AHF rig slots, drawn on the jointed body. The player entity follows the
 * torso (client moves ignored) until released, then stands where the body lies.
 */
public final class Ragdolls {

    private Ragdolls() {
    }

    /** Who keeps a player on the ground; up only once nobody does. */
    public enum Reason {DOWNED, KNOCKDOWN}

    /** {@link Reason#DOWNED}. */
    public static void set(ServerPlayer player, boolean on) {
        set(player, Reason.DOWNED, on);
    }

    /** On: starts from the current rig pose (waits while riding). Off: stand-up blend. No-op with the system off. */
    public static void set(ServerPlayer player, Reason reason, boolean on) {
        if (WFSystems.enabled("ragdoll")) {
            RagdollServer.set(player, reason, on);
        }
    }

    /** Server: some {@link Reason} still keeps the player down. */
    public static boolean held(ServerPlayer player) {
        return WFSystems.enabled("ragdoll") && RagdollServer.held(player);
    }

    /** Server: unconscious ({@link Reason#DOWNED}); a player only knocked over is awake. False with the system off. */
    public static boolean downed(ServerPlayer player) {
        return WFSystems.enabled("ragdoll") && RagdollServer.downed(player);
    }

    /**
     * Server: a free lying body gets into prone along the player's view, or with {@code stand} onto its feet, by
     * itself, over the side, sitting up or turning on the knees as it lies. Held down until released with {@link #set}; hits wait for {@link #fallBack}. False: no
     * floor or no room, or not a free running body.
     */
    public static boolean getUp(ServerPlayer player, boolean stand) {
        return WFSystems.enabled("ragdoll") && RagdollServer.getUp(player, stand);
    }

    /**
     * {@link #getUpLeft} from which the AHF stance changes: its blend out of DOWNED (12 ticks + sync) hides under the still
     * drawn body.
     */
    public static final int STANCE_LEAD = 16;

    /** Server: ticks until up, 0 arrived, -1 not getting up (interrupted: downed, carried, floor gone). */
    public static int getUpLeft(ServerPlayer player) {
        return WFSystems.enabled("ragdoll") ? RagdollServer.getUpLeft(player) : -1;
    }

    /** Server: a body getting up goes down again from where it is. */
    public static void fallBack(ServerPlayer player) {
        if (WFSystems.enabled("ragdoll")) {
            RagdollServer.fallBack(player);
        }
    }

    /** Server: centre of mass speed of a running body, m/s; NaN when it is not simulating. */
    public static double speed(LivingEntity body) {
        Vec3 v = velocity(body);
        return v == null ? Double.NaN : v.length();
    }

    /** Server: centre of mass velocity of a running body, m/s; null when it is not simulating. */
    public static @Nullable Vec3 velocity(LivingEntity body) {
        return WFSystems.enabled("ragdoll") ? RagdollServer.velocity(body) : null;
    }

    /** Server: {@link #velocity} of a running body, else how the entity itself moves; m/s. */
    public static Vec3 motion(LivingEntity entity) {
        Vec3 body = velocity(entity);
        return body != null ? body : Actors.movement(entity).scale(20.0);
    }

    /** Body owned by physics (including the stand-up blend). */
    public static boolean active(Entity entity) {
        return RagdollStore.of(entity.level().isClientSide).track(entity.getId()) != null;
    }

    /**
     * Linear impulse, N s, on the body nearest {@code at}; before the ragdoll starts it is held a moment, so the hit
     * that knocks a player out also throws them.
     */
    public static void impulse(ServerPlayer player, Vec3 at, Vec3 impulse) {
        if (WFSystems.enabled("ragdoll")) {
            RagdollServer.impulse(player, at, impulse);
        }
    }

    /** Server: the fall ending this tick is already charged; the body it turns into starts with its speed, unhurt by it. */
    public static void landed(ServerPlayer player) {
        if (WFSystems.enabled("ragdoll")) {
            RagdollServer.landed(player);
        }
    }

    /**
     * Server: lost balance on the feet: the body {@link #set} next goes over about {@code floor}, its middle, {@code height} up,
     * at {@code (vx, vz)} m/s, hands already coming up.
     */
    public static void toppled(ServerPlayer player, double floor, double height, double vx, double vz) {
        if (WFSystems.enabled("ragdoll")) {
            RagdollServer.toppled(player, floor, height, vx, vz);
        }
    }

    /** Entity tag: a client sim draws the corpse; server-side corpse motion is invisible. */
    public static final String CLIENT_CORPSE = "wflib_client_ragdoll";

    /** Values in {@link #state}. */
    public static final int STATE = RagdollServer.STATE;

    /**
     * {@code corpse} (inert: never stands, no fall damage) takes {@code from}'s body: the running sim with its pose
     * when ragdolled, else one started from {@code from}'s rig with its held hits. Call before spawning {@code corpse};
     * it is placed on the body.
     */
    public static void handOff(LivingEntity from, LivingEntity corpse) {
        RagdollServer.handOff(from, corpse);
    }

    /** Inert body from a saved {@link #state}. */
    public static void restore(LivingEntity corpse, double[] state) {
        RagdollServer.restore(corpse, state);
    }

    /** {@link #STATE} values to persist; null when not simulating. */
    public static @Nullable double[] state(LivingEntity entity) {
        return RagdollServer.state(entity);
    }

    /**
     * Server: {@code body} lifted onto {@code carrier}'s shoulder and held there; null lets go (momentum kept). Refused
     * (false): not a running body, already carried, carrier ragdolled. Dropped by the ragdoll itself when the carrier
     * dies, leaves, ragdolls or slips away, and when the body stands up or ends: poll {@link #carrier}.
     */
    public static boolean carry(LivingEntity body, @Nullable LivingEntity carrier) {
        return WFSystems.enabled("ragdoll") && RagdollServer.carry(body, carrier);
    }

    /**
     * {@link #carry}, but only {@code limb} is held: its far end {@code reach} ahead of {@code carrier}'s body, {@code height}
     * up, the rest trailing on the ground.
     */
    public static boolean drag(LivingEntity body, LivingEntity carrier, Limb limb, double reach, double height) {
        return WFSystems.enabled("ragdoll") && RagdollServer.drag(body, carrier, limb.part, reach, height);
    }

    public enum Limb {
        LEFT_ARM(Skeleton.LEFT_FOREARM), RIGHT_ARM(Skeleton.RIGHT_FOREARM), LEFT_LEG(Skeleton.LEFT_SHIN),
        RIGHT_LEG(Skeleton.RIGHT_SHIN);

        final int part;

        Limb(int part) {
            this.part = part;
        }
    }

    /** Server: where {@code limb}'s lower half is; null when the body is not simulating. */
    public static @Nullable Vec3 position(LivingEntity body, Limb limb) {
        return WFSystems.enabled("ragdoll") ? RagdollServer.part(body, limb.part) : null;
    }

    /** Server. */
    public static @Nullable LivingEntity carrier(Entity body) {
        return WFSystems.enabled("ragdoll") ? RagdollServer.carrier(body) : null;
    }

    /** Server: world y of a running body's torso; NaN when it is not simulating. */
    public static double torsoY(LivingEntity body) {
        return WFSystems.enabled("ragdoll") ? RagdollServer.torsoY(body) : Double.NaN;
    }

    /**
     * Server: a rope from a running body's torso to {@code anchor}, {@code length} blocks long, for this tick (call every tick it
     * should hold). Slack it does nothing; taut it pulls the body like a spring, so the body drags along the ground against
     * friction, hangs under its own weight, and falls when the rope is let go or goes slack. False when the body is not
     * simulating or is carried.
     */
    public static boolean tether(LivingEntity body, Vec3 anchor, double length) {
        return WFSystems.enabled("ragdoll") && RagdollServer.tether(body, anchor, length);
    }

    /** Explosion throw / round shove, as a ragdolled player gets. */
    public static void hit(LivingEntity entity, DamageSource source, float damage) {
        RagdollServer.react(entity, source, damage);
    }

    /** Blast: body thrown along {@code velocity} (m/s), arms flung away, legs dragged behind, randomised per limb. */
    public static void blast(ServerPlayer player, Vec3 velocity) {
        if (WFSystems.enabled("ragdoll")) {
            RagdollServer.blast(player, velocity);
        }
    }
}
