package com.wf.wflib.missile.flight;

import com.wf.wflib.missile.api.MissileEntity;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import com.wf.wflib.missile.api.FlightContext;
import com.wf.wflib.missile.api.FlightStage;


public final class InterceptStage implements FlightStage {

    public static final InterceptStage INSTANCE = new InterceptStage();

    private static final double CLEAR_MARGIN = 3.0;
    private static final int CLEAR_SCAN_RADIUS = 3;
    private static final int MAX_CLEAR_TICKS = 40;

    private InterceptStage() {
    }

    private static boolean clearedLaunchWalls(MissileEntity missile) {
        Level level = missile.level();
        int cx = Mth.floor(missile.getX());
        int cz = Mth.floor(missile.getZ());
        int top = level.getMinBuildHeight();
        for (int ox = -CLEAR_SCAN_RADIUS; ox <= CLEAR_SCAN_RADIUS; ox++) {
            for (int oz = -CLEAR_SCAN_RADIUS; oz <= CLEAR_SCAN_RADIUS; oz++) {
                int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING, cx + ox, cz + oz);
                if (h > top) {
                    top = h;
                }
            }
        }
        return missile.getY() >= top + CLEAR_MARGIN;
    }

    @Override
    public Vec3 guide(MissileEntity missile, FlightContext ctx) {
        if (missile.flight().getPhase() == MissileEntity.Phase.ASCEND) {
            Vec3 v = missile.getDeltaMovement();
            return v.lengthSqr() > 1.0E-6 ? v.normalize().scale(missile.flight().getCruiseSpeed())
                    : new Vec3(0.0, missile.flight().getCruiseSpeed(), 0.0);
        }
        Vec3 to = ctx.target().subtract(ctx.position());
        double len = to.length();
        if (len < 1.0E-6) {
            return missile.getDeltaMovement();
        }
        return to.scale(missile.flight().getCruiseSpeed() / len);
    }

    @Override
    @Nullable
    public MissileEntity.Phase next(MissileEntity missile, FlightContext ctx) {
        if (missile.flight().getPhase() == MissileEntity.Phase.ASCEND
                && (clearedLaunchWalls(missile) || missile.tickCount >= MAX_CLEAR_TICKS)) {
            return MissileEntity.Phase.CRUISE;
        }
        return null;
    }

    @Override
    public String id() {
        return "intercept";
    }
}
