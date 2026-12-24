package com.wf.wflib.audio.api;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;

import java.util.List;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.explosion.api.ExplosionSounds;
import com.wf.wflib.platform.ids.Ids;

/** Built-in blast layers, {@link AudioCategory#EXPLOSIONS}. Near recording close, far recording faded in past it, low
 * end near, tail = surroundings. */
public final class Blasts {
    private static final ResourceLocation VANILLA = SoundEvents.GENERIC_EXPLODE.value().getLocation();
    private static final ResourceLocation THUMP = Ids.of(WFLib.MODID, "blast.thump");
    private static final ResourceLocation SMALL_TAIL = Ids.of(WFLib.MODID, "blast.small.tail");
    private static final ResourceLocation LARGE_TAIL = Ids.of(WFLib.MODID, "blast.large.tail");

    /** {@link #large} range below which the near layer is a shell, not a bomb. */
    private static final float BOMB_RANGE = 200;

    private Blasts() {
    }

    /** Grenade-to-shell blast. */
    public static List<SoundSpec> small() {
        return List.of(
                new SoundSpec(ExplosionSounds.EXPLOSION_SMALL_NEAR.getId(), 1, 0.95F, 0.1F, 150, 0),
                new SoundSpec(ExplosionSounds.EXPLOSION_SMALL_FAR.getId(), 0.9F, 0.95F, 0.1F, 400, 0, 60),
                thump(0.5F, 1, 100),
                tail(SMALL_TAIL, 0.5F, 400));
    }

    /** Shell / bomb / missile blast; {@code range}: near layer reach, far layer carries 3x. */
    public static List<SoundSpec> large(float range) {
        var near = range < BOMB_RANGE ? ExplosionSounds.EXPLOSION_MEDIUM_NEAR : ExplosionSounds.EXPLOSION_LARGE_NEAR;
        return List.of(
                new SoundSpec(near.getId(), 1, 0.9F, 0.2F, range, 0),
                new SoundSpec(ExplosionSounds.EXPLOSION_LARGE_FAR.getId(), 1, 0.9F, 0.2F, 3 * range, 0, 0.4F * range),
                thump(0.6F, 0.9F, range),
                tail(LARGE_TAIL, 0.7F, 3 * range));
    }

    /** Vanilla report for minor pops (interceptor graze, APS charge, drone debris); {@code range} blocks. */
    public static List<SoundSpec> pop(float range, float pitch) {
        return List.of(new SoundSpec(VANILLA, 0.8F, pitch, 0.1F, range, 0),
                thump(0.5F, pitch, range / 2),
                tail(SMALL_TAIL, 0.35F, range));
    }

    /** Low end under a blast's own recording; {@code range}: its reach. */
    public static SoundSpec thump(float volume, float pitch, float range) {
        return new SoundSpec(THUMP, volume, pitch, 0.1F, range, 0);
    }

    /** Surroundings' answer to a grenade-size blast. */
    public static SoundSpec smallTail(float volume, float range) {
        return tail(SMALL_TAIL, volume, range);
    }

    private static SoundSpec tail(ResourceLocation event, float volume, float range) {
        return SoundSpec.tail(event, volume, 0.95F, 0.1F, range);
    }

    public static List<SoundSpec> sonicBoom() {
        return List.of(new SoundSpec(ExplosionSounds.SONIC_BOOM.getId(), 1, 0.8F, 0.2F, 600, 0),
                tail(LARGE_TAIL, 0.5F, 600));
    }
}
