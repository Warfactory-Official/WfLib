package com.wf.wflib.mist.api.spray;

import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** One parcel at contact, server-side. Valid only during the {@link SprayJet.Hit} call. */
public final class SprayContact {

    Fluid fluid;
    SprayJet jet;
    @Nullable
    SprayPayload payload;
    SprayStream stream;
    double x, y, z, vx, vy, vz;
    int age;
    boolean burning;
    boolean ended;
    RandomSource random;

    public SprayContact() {
    }

    /** Sim-side fill. */
    public void set(Fluid fluid, SprayJet jet, @Nullable SprayPayload payload, SprayStream stream, double x, double y,
                    double z, double vx, double vy, double vz, int age, boolean burning, RandomSource random) {
        this.fluid = fluid;
        this.jet = jet;
        this.payload = payload;
        this.stream = stream;
        this.x = x;
        this.y = y;
        this.z = z;
        this.vx = vx;
        this.vy = vy;
        this.vz = vz;
        this.age = age;
        this.burning = burning;
        this.ended = false;
        this.random = random;
    }

    public Fluid fluid() {
        return fluid;
    }

    public SprayJet jet() {
        return jet;
    }

    @Nullable
    public SprayPayload payload() {
        return payload;
    }

    public SprayStream stream() {
        return stream;
    }

    public Entity owner() {
        return stream.owner();
    }

    public Vec3 position() {
        return new Vec3(x, y, z);
    }

    public Vec3 velocity() {
        return new Vec3(vx, vy, vz);
    }

    public int age() {
        return age;
    }

    /** {@code 1 - age/maxAge}. */
    public double intensity() {
        return 1D - (double) age / jet.maxAge();
    }

    public boolean burning() {
        return burning;
    }

    public RandomSource random() {
        return random;
    }

    /** Ends the parcel after this contact. */
    public void end() {
        this.ended = true;
    }

    public boolean ended() {
        return ended;
    }
}
