package com.wf.wflib.particle.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** Tinted flame: {@code rgb} x the stock ramp's brightness; {@code glow} false => alpha-blended. */
public record FireFlameOptions(int rgb, boolean glow) implements ParticleOptions {
    public static final MapCodec<FireFlameOptions> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.INT.fieldOf("rgb").forGetter(FireFlameOptions::rgb),
            Codec.BOOL.fieldOf("glow").forGetter(FireFlameOptions::glow)).apply(i, FireFlameOptions::new));
    public static final StreamCodec<ByteBuf, FireFlameOptions> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.INT, FireFlameOptions::rgb, ByteBufCodecs.BOOL, FireFlameOptions::glow,
            FireFlameOptions::new);

    @Override
    public ParticleType<?> getType() {
        return WFParticles.FIRE_FLAME.get();
    }
}
