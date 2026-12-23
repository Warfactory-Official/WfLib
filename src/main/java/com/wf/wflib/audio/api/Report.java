package com.wf.wflib.audio.api;

import com.wf.wflib.ammo.api.Calibre;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Muzzle report class: layers every weapon of the class shares, played beside its own recording. {@link #layers}:
 * thump (low end, near), far report, tail (surroundings).
 */
public enum Report {
    PISTOL("light", 0.5F, 1.15F, 40, 24, 300),
    RIFLE("rifle", 0.6F, 1, 60, 28, 600),
    SHOTGUN("rifle", 0.6F, 0.85F, 60, 28, 400),
    /** 12.7 mm .. autocannon, launchers. */
    HEAVY("heavy", 0.75F, 1, 100, 50, 1000),
    CANNON("cannon", 1, 1, 250, 160, 2000);

    public static final StreamCodec<ByteBuf, Report> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(i -> values()[i], Report::ordinal);
    private static final float PITCH_RANDOM = 0.08F;

    private final float reach;
    private final List<SoundSpec> layers;

    /** {@code thump} / {@code far} / {@code reach}: thump range, far layer's {@code from}, far + tail range; blocks. */
    Report(String set, float volume, float pitch, float thump, float far, float reach) {
        this.reach = reach;
        this.layers = List.of(
                new SoundSpec(id(set, "thump"), volume, pitch, PITCH_RANDOM, thump, 0),
                new SoundSpec(id(set, "far"), volume, pitch, PITCH_RANDOM, reach, 0, far),
                SoundSpec.tail(id(set, "tail"), 0.85F * volume, pitch, PITCH_RANDOM, reach));
    }

    private static ResourceLocation id(String set, String layer) {
        return Ids.of(WFLib.MODID, "report." + set + "." + layer);
    }

    public static Report of(Calibre c) {
        return switch (c.kind()) {
            case PISTOL, GRENADE -> PISTOL;
            case SHOTSHELL -> SHOTGUN;
            case RIFLE -> c.bulletMm() < 12 ? RIFLE : HEAVY;
            case AUTOCANNON, ROCKET -> HEAVY;
            case TANK -> CANNON;
        };
    }

    public List<SoundSpec> layers() {
        return layers;
    }

    /** Blocks past which nothing is heard. */
    public float reach() {
        return reach;
    }
}
