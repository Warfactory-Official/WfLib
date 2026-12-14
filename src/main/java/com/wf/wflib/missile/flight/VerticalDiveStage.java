package com.wf.wflib.missile.flight;

import com.wf.wflib.missile.api.MissileEntity;
import net.minecraft.world.phys.Vec3;
import com.wf.wflib.missile.api.FlightContext;
import com.wf.wflib.missile.api.FlightStage;


public final class VerticalDiveStage implements FlightStage {

    public static final VerticalDiveStage INSTANCE = new VerticalDiveStage();

    private static final double DIVE_SPEED = 18.0;

    private VerticalDiveStage() {
    }

    @Override
    public double terminalSpeed(MissileEntity missile) {
        return Math.max(missile.flight().getCruiseSpeed(), DIVE_SPEED);
    }

    @Override
    public Vec3 guide(MissileEntity missile, FlightContext ctx) {
        return AttackStage.guideDive(missile, ctx, DIVE_SPEED);
    }

    @Override
    public String id() {
        return "dive";
    }
}
