package com.wf.wflib.knockdown;

import com.wf.ahf.stance.AhfStance;
import com.wf.ahf.stance.Posture;
import com.wf.ahf.stance.StanceRequest;
import com.wf.ahf.stance.StanceState;
import com.wf.wflib.damage.api.BodyImpulses;
import com.wf.wflib.knockdown.api.Knockdowns;
import com.wf.wflib.ragdoll.api.Ragdolls;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/** Hits of one tick are summed, judged once in {@code TickOrder.KNOCKDOWN}. */
public final class KnockdownServer {

    private static final int DOWN_TICKS = 20, CALM_TICKS = 8;
    private static final double MAX_SEVERITY = 3.0;
    private static final double CALM_SPEED = 0.6;
    private static final double PRONE_BLAST = 0.5;

    private static final Map<ServerPlayer, State> STATES = new ConcurrentHashMap<>();

    private static final class State {
        final Balance balance = new Balance();
        final StaggerServer stagger;
        /** Horizontal impulse x height above the feet, N m s. */
        double momentX, momentZ;
        Vec3 push = Vec3.ZERO, ram = Vec3.ZERO;
        /** Landing, in units of the fall that floors. */
        double fall;
        boolean down, rising;
        /** Released under a low ceiling without keys out of prone: up as soon as there is room. */
        boolean cramped;
        int age, calm, least;

        State(ServerPlayer p) {
            stagger = new StaggerServer(p);
        }
    }

    static final BodyImpulses.Listener LISTENER = new BodyImpulses.Listener() {
        @Override
        public void hit(ServerPlayer p, Vec3 at, Vec3 impulse) {
            if (exempt(p)) {
                return;
            }
            State s = STATES.computeIfAbsent(p, k -> new State(k));
            double arm = Mth.clamp(at.y - p.getY(), 0.0, p.getBbHeight());
            synchronized (s) {
                s.momentX += impulse.x * arm;
                s.momentZ += impulse.z * arm;
            }
        }

        @Override
        public void blast(ServerPlayer p, Vec3 push) {
            if (exempt(p)) {
                return;
            }
            State s = STATES.computeIfAbsent(p, k -> new State(k));
            synchronized (s) {
                s.push = s.push.add(push);
            }
        }

        @Override
        public void ram(ServerPlayer p, Vec3 at, Vec3 gained) {
            if (exempt(p)) {
                return;
            }
            State s = STATES.computeIfAbsent(p, k -> new State(k));
            synchronized (s) {
                if (gained.lengthSqr() > s.ram.lengthSqr()) {
                    s.ram = gained;
                }
            }
        }
    };

    static void onFall(LivingFallEvent event) {
        double limit = KnockdownConfig.FALL_BLOCKS.get(), fall = event.getDistance() * event.getDamageMultiplier();
        if (limit == 0 || fall <= limit || !(event.getEntity() instanceof ServerPlayer p) || exempt(p) || Ragdolls.active(p)) {
            return;
        }
        State s = STATES.computeIfAbsent(p, k -> new State(k));
        synchronized (s) {
            s.fall = fall / limit;
        }
        Ragdolls.landed(p);
    }

    private static final Map<ServerPlayer, BiConsumer<Double, Double>> WATCHES = new ConcurrentHashMap<>();

    private KnockdownServer() {
    }

    public static String verdict(double load) {
        return load >= Balance.FALL ? "down" : load >= Balance.STAGGER ? "stagger" : "stands";
    }

    /** Next judged hit on {@code p}: its own topple ratio, load it was judged at. */
    public static void watch(ServerPlayer p, BiConsumer<Double, Double> then) {
        WATCHES.put(p, then);
    }

    public static boolean exempt(ServerPlayer p) {
        return p.getAbilities().invulnerable || p.isSpectator() || p.isPassenger() || !p.isAlive();
    }

    public static boolean down(ServerPlayer p) {
        State s = STATES.get(p);
        return s != null && s.down;
    }

    static void tick(ServerLevel level) {
        for (Iterator<Map.Entry<ServerPlayer, State>> it = STATES.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<ServerPlayer, State> e = it.next();
            ServerPlayer p = e.getKey();
            if (p.isRemoved() || !p.isAlive()) {
                e.getValue().stagger.cancel();
                it.remove();
                continue;
            }
            if (p.level() != level) {
                continue;
            }
            State s = e.getValue();
            synchronized (s) {
                judge(p, s);
                if (!s.down && s.stagger.tick()) {
                    floor(p, s, Balance.FALL);
                }
                if (s.down) {
                    lie(p, s);
                } else if (s.cramped) {
                    s.cramped = AhfStance.posture(p) == Posture.PRONE && !AhfStance.request(p, StanceRequest.STAND);
                } else if (s.balance.steady() && s.stagger.idle()) {
                    s.stagger.cancel();
                    it.remove();
                }
            }
        }
    }

    private static void judge(ServerPlayer p, State s) {
        Vec3 way = new Vec3(s.momentX, 0.0, s.momentZ);
        Vec3 push = s.push, ram = s.ram;
        s.momentX = 0.0;
        s.momentZ = 0.0;
        s.push = Vec3.ZERO;
        s.ram = Vec3.ZERO;
        double ratio = ratio(p, way.length(), push.length(), ram.length());
        double load = Math.max(s.balance.take(ratio), s.fall);
        if (push.lengthSqr() > 0 || ram.lengthSqr() > 0) {
            s.stagger.disturb();
        }
        s.fall = 0;
        BiConsumer<Double, Double> watch = ratio > 0 ? WATCHES.remove(p) : null;
        if (watch != null) {
            watch.accept(ratio, load);
        }
        if (load >= Balance.FALL) {
            if (s.down) {
                s.least = Math.max(s.least, s.age + (int) (DOWN_TICKS * Math.min(load, MAX_SEVERITY)));
                if (s.rising) {
                    s.rising = false;
                    s.calm = 0;
                    Ragdolls.fallBack(p);
                }
                return;
            }
            floor(p, s, load);
        } else if (load >= Balance.STAGGER && !s.down && !Ragdolls.active(p) && way.add(push).add(ram).lengthSqr() > 0.0) {
            Vec3 dir = way.lengthSqr() > 0.0 ? way.normalize() : push.add(ram).multiply(1, 0, 1).normalize();
            s.stagger.shove(dir.x * load, dir.z * load);
        }
    }

    /** Still on the stagger's feet: the body starts from that pose. */
    private static void floor(ServerPlayer p, State s, double load) {
        s.down = true;
        s.age = 0;
        s.calm = 0;
        s.least = (int) (DOWN_TICKS * Math.min(load, MAX_SEVERITY));
        Ragdolls.set(p, Ragdolls.Reason.KNOCKDOWN, true);
    }

    static void begun(ServerPlayer p, int shove) {
        State s = STATES.get(p);
        if (s != null) {
            synchronized (s) {
                s.stagger.begun(shove);
            }
        }
    }

    private static double ratio(ServerPlayer p, double moment, double push, double ram) {
        Posture posture = AhfStance.posture(p);
        if (posture.lying() || p.isInWater()) {
            return push * PRONE_BLAST / Balance.BLAST_FALL + ram / Balance.RAM_FALL;
        }
        double base = posture == Posture.STAND ? Balance.STANDING_BASE : Balance.LOW_BASE;
        double r = Balance.GAIN * moment / Balance.capacity(p.getBbHeight(), base) + push / Balance.BLAST_FALL
                + ram / Balance.RAM_FALL;
        return p.onGround() || p.onClimbable() ? r : r * Balance.AIRBORNE;
    }

    private static void lie(ServerPlayer p, State s) {
        s.age++;
        if (s.age > 1) {
            s.stagger.cancel();
        }
        double speed = Ragdolls.speed(p);
        if (Double.isNaN(speed)) {
            // Not begun yet, or ended by the ragdoll itself (mounted, other level).
            if (s.age > 2) {
                rise(p, s);
            }
            return;
        }
        if (s.rising) {
            int left = Ragdolls.getUpLeft(p);
            if (left < 0) {
                s.rising = false;
                s.calm = 0;
            } else {
                if (left <= Ragdolls.STANCE_LEAD) {
                    if (Knockdowns.endsProne()) {
                        prone(p);
                    } else if (AhfStance.getOrCreate(p).downed()) {
                        AhfStance.setDowned(p, false);
                    }
                }
                if (left == 0) {
                    rise(p, s);
                }
                return;
            }
        }
        // After the sim took the standing pose; again when medical lifts the shared lock.
        StanceState stance = AhfStance.getOrCreate(p);
        if (!stance.downed()) {
            AhfStance.setDowned(p, true);
        }
        s.calm = speed < CALM_SPEED ? s.calm + 1 : 0;
        if (s.age >= s.least && (s.calm >= CALM_TICKS || p.isInWater())) {
            if (p.isInWater() || !Ragdolls.getUp(p, !Knockdowns.endsProne())) {
                rise(p, s);
            } else {
                s.rising = true;
            }
        }
    }

    /** Lock off first: AHF refuses every request under it. */
    private static void prone(ServerPlayer p) {
        if (AhfStance.getOrCreate(p).downed()) {
            AhfStance.setDowned(p, false);
        }
        if (AhfStance.posture(p) != Posture.PRONE) {
            AhfStance.request(p, StanceRequest.STAND.withPosture(Posture.PRONE));
        }
    }

    private static void rise(ServerPlayer p, State s) {
        s.down = false;
        s.rising = false;
        Ragdolls.set(p, Ragdolls.Reason.KNOCKDOWN, false);
        if (Ragdolls.held(p)) {
            return;
        }
        if (!Knockdowns.endsProne() || p.isInWater() || p.isPassenger()) {
            AhfStance.setDowned(p, false);
            s.cramped = !Knockdowns.endsProne();
        } else {
            prone(p);
        }
    }

    static void stopped() {
        STATES.clear();
        StaggerRun.of(false).clear();
        WATCHES.clear();
    }
}
