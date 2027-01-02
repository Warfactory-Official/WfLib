package com.wf.wflib.emote;

import com.wf.ahf.hook.AhfHooks;
import com.wf.ahf.pose.PoseClip;
import com.wf.wflib.ragdoll.api.Ragdolls;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Runs by entity id, one store per logical side (integrated server + client share the JVM); AHF reads them here. */
public final class EmotePlayback {
    public static final EmotePlayback SERVER = new EmotePlayback(), CLIENT = new EmotePlayback();

    public static final AhfHooks.RigPose HOOK = new AhfHooks.RigPose() {
        @Override
        public boolean active(LivingEntity e) {
            return of(e).runs.containsKey(e.getId()) && !Ragdolls.active(e);
        }

        @Override
        public double pose(LivingEntity e, float pt, double x, double y, double z, double bodyYaw, double[][] out) {
            EmotePlayback side = of(e);
            EmoteRun run = side.runs.get(e.getId());
            if (run == null || Ragdolls.active(e)) {
                return 0;
            }
            double yaw = Mth.wrapDegrees(e.yHeadRotO + Mth.wrapDegrees(e.yHeadRot - e.yHeadRotO) * pt - bodyYaw);
            return run.pose(side.clock + pt, Math.toRadians(yaw), Math.toRadians(Mth.lerp(pt, e.xRotO, e.getXRot())), out);
        }
    };

    private final Map<Integer, EmoteRun> runs = new ConcurrentHashMap<>();
    private volatile long clock;

    private EmotePlayback() {
    }

    private static EmotePlayback of(LivingEntity e) {
        return e.level().isClientSide ? CLIENT : SERVER;
    }

    /** One tick; runs blended out are gone. */
    public void tick() {
        clock++;
        runs.values().removeIf(run -> run.over(clock));
    }

    /** @param age ticks since it began elsewhere; a run already going is joined without a blend */
    void play(int entity, Emote emote, int age) {
        play(entity, emote.clip(), emote.fadeIn(), emote.fadeOut(), age);
    }

    public void play(int entity, PoseClip clip, int fadeIn, int fadeOut, int age) {
        runs.compute(entity, (id, before) -> EmoteRun.begin(clip, clock - age, fadeIn, fadeOut, age == 0 ? before : null));
    }

    public void stop(int entity) {
        runs.computeIfPresent(entity, (id, run) -> run.stopped(clock));
    }

    public void drop(int entity) {
        runs.remove(entity);
    }

    public void clear() {
        runs.clear();
    }

    /** Playing or blending out. */
    public boolean active(int entity) {
        return runs.containsKey(entity);
    }

    /** Playing, not blending out. */
    public boolean playing(int entity) {
        EmoteRun run = run(entity);
        return run != null && !run.stopping();
    }

    @Nullable EmoteRun run(int entity) {
        return runs.get(entity);
    }

    boolean finished(int entity) {
        EmoteRun run = run(entity);
        return run == null || run.finished(clock);
    }
}
