package com.wf.wflib.laser.api.client;

import com.wf.wflib.laser.LaserBeamPacket;
import com.wf.wflib.laser.client.LaserBeams;
import net.minecraft.world.phys.Vec3;

/** Client-drawn beam tick (owner prediction; the server's {@code LaserDamage.draw} excludes the owner). */
public final class LocalBeams {
    private LocalBeams() {
    }

    /** {@code rgb}: visible colour, {@link LaserBeamPacket#INFRARED} => near-IR. */
    public static void draw(Vec3 from, Vec3 to, int rgb) {
        LaserBeams.accept(new LaserBeamPacket(from.toVector3f(), to.toVector3f(), rgb));
    }
}
