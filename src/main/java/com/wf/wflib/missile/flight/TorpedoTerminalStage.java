package com.wf.wflib.missile.flight;

import com.wf.wflib.missile.api.MissileEntity;
import net.minecraft.world.phys.Vec3;
import com.wf.wflib.missile.api.FlightContext;
import com.wf.wflib.missile.api.FlightStage;

public final class TorpedoTerminalStage implements FlightStage {

    public static final TorpedoTerminalStage INSTANCE = new TorpedoTerminalStage();

    private static final double SPRINT = 1.6;

    private TorpedoTerminalStage() {
    }

    @Override
    public Vec3 guide(MissileEntity missile, FlightContext ctx) {
        Vec3 toTarget = ctx.target().subtract(ctx.position());
        double range = toTarget.length();
        if (range < 1.0E-4) {
            return missile.getDeltaMovement();
        }
        return toTarget.scale(missile.flight().getCruiseSpeed() * SPRINT / range);
    }

    @Override
    public String id() {
        return "torpedo_terminal";
    }
}
