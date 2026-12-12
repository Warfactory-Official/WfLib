package com.wf.wflib.particle.api.client;

import com.wf.wflib.particle.api.FireFlameOptions;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.*;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import com.wf.wflib.particle.client.WFParticleRenderTypes;
import org.jetbrains.annotations.Nullable;

public class FlameParticle extends TextureSheetParticle {

    /** -1 = stock ramp. */
    private final int tint;
    private final boolean glow;

    protected FlameParticle(ClientLevel level, double x, double y, double z) {
        this(level, x, y, z, -1, true);
    }

    protected FlameParticle(ClientLevel level, double x, double y, double z, int tint, boolean glow) {
        super(level, x, y, z);
        this.tint = tint;
        this.glow = glow;
        this.lifetime = 8 + this.random.nextInt(8);
        this.quadSize = 0.4F + this.random.nextFloat() * 0.3F;
        this.hasPhysics = false;
        this.xd = (this.random.nextDouble() - 0.5) * 0.02;
        this.yd = 0.02 + this.random.nextDouble() * 0.03;
        this.zd = (this.random.nextDouble() - 0.5) * 0.02;
    }

    @Override
    public void tick() {
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;

        if (this.age++ >= this.lifetime) {
            this.remove();
            return;
        }

        this.yd += 0.002;
        this.xd *= 0.9;
        this.zd *= 0.9;
        this.move(this.xd, this.yd, this.zd);

        float life = (float) this.age / this.lifetime;
        if (tint >= 0) {
            float k = Mth.clamp(1.0F - life * 0.3F, 0F, 1F);
            this.rCol = (tint >> 16 & 255) / 255F * k;
            this.gCol = (tint >> 8 & 255) / 255F * k;
            this.bCol = (tint & 255) / 255F * k;
            this.alpha = Mth.clamp((float) Math.pow(1F - life, 0.5), 0F, 1F) * 0.85F;
            return;
        }
        float r = Mth.clamp(1.0F - life * 0.3F, 0F, 1F);
        float g = Mth.clamp(0.6F * (1F - life) + 0.1F, 0F, 1F);
        float b = 0.05F;
        float w = Mth.clamp((life - 0.55F) / 0.45F, 0F, 1F);
        this.rCol = r + (1F - r) * w;
        this.gCol = g + (1F - g) * w;
        this.bCol = b + (1F - b) * w;
        this.alpha = Mth.clamp((float) Math.pow(1F - life, 0.5), 0F, 1F) * 0.85F;
    }

    @Override
    public int getLightColor(float partialTick) {
        return glow ? 240 : super.getLightColor(partialTick);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return glow ? WFParticleRenderTypes.ADDITIVE : ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public static class Provider implements ParticleProvider<SimpleParticleType> {

        public Provider(SpriteSet sprites) {
            ParticleSprites.FLAME.set(sprites);
        }

        @Nullable
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double xSpeed, double ySpeed, double zSpeed) {
            FlameParticle particle = new FlameParticle(level, x, y, z);
            particle.pickSprite(ParticleSprites.FLAME.get());
            return particle;
        }
    }

    public static class Tinted implements ParticleProvider<FireFlameOptions> {

        public Tinted(SpriteSet sprites) {
            ParticleSprites.FLAME.set(sprites);
        }

        @Override
        public Particle createParticle(FireFlameOptions o, ClientLevel level, double x, double y, double z,
                                       double xSpeed, double ySpeed, double zSpeed) {
            FlameParticle particle = new FlameParticle(level, x, y, z, o.rgb() & 0xFFFFFF, o.glow());
            particle.pickSprite(ParticleSprites.FLAME.get());
            return particle;
        }
    }
}
