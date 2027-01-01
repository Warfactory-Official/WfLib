package com.wf.wflib.orbital;

import com.wf.wflib.core.api.Ground;
import net.minecraft.core.SectionPos;
import com.wf.wflib.missile.api.SimMissileManager;
import com.wf.wflib.missile.api.MissileEntity;
import com.wf.wflib.missile.api.SimMissile;
import com.wf.wflib.warhead.api.Warheads;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;
import com.wf.wflib.orbital.api.Satellite;
import com.wf.wflib.platform.ids.Ids;

public final class OrbitalDrop {

    public static final ResourceLocation CARGO_LANDING =
            Ids.of("wflib", "cargo_landing");
    public static final ResourceLocation CARGO_LANDING_SOFT =
            Ids.of("wflib", "cargo_landing_soft");
    public static final ResourceLocation KINETIC_ROD =
            Ids.of("wflib", "kinetic_rod");

    static final double OVERSHOOT = 2000.0;
    static final double IMPACT_RANGE = 60.0;

    private OrbitalDrop() {
    }

    public static UUID release(ServerLevel level, Satellite self, double targetX, double targetZ,
                        ResourceLocation warhead, double speed, float rcs) {
        long now = level.getGameTime();
        Ground ground = Ground.of(level);
        Vec3 aim = new Vec3(targetX, OrbitalConfig.RELEASE_ALTITUDE, targetZ);
        Vec3 above = ground.seen(aim, self.position(ground, now));
        double dx = above.x - targetX;
        double dz = above.z - targetZ;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0) {
            double heading = self.elements().heading();
            dx = -Math.cos(heading);
            dz = -Math.sin(heading);
            len = 1.0;
        }
        double ux = dx / len;
        double uz = dz / len;

        SimMissile sm = new SimMissile();
        sm.id = UUID.randomUUID();
        course(ground, sm, aim, ux, uz);
        sm.simOnly = true;
        sm.simY = OrbitalConfig.RELEASE_ALTITUDE;
        sm.speed = speed;
        sm.cruiseMode = MissileEntity.CruiseMode.HIGH_ALTITUDE;
        sm.cruiseAltitude = OrbitalConfig.RELEASE_ALTITUDE;
        sm.maxTurnRate = 0.0;
        sm.detonationId = Warheads.exists(warhead) ? warhead : Warheads.parse("inert");
        sm.fuel = 20000;
        sm.fuelCapacity = 20000;
        sm.rcs = rcs;
        sm.teamId = self.owner();
        sm.lastGameTime = now;
        sm.role = SimMissile.Role.NORMAL;
        SimMissileManager.tier(level).add(sm);
        OrbitalDescentData.get(level).add(sm.id,
                new OrbitalDescentData.Descent(targetX, targetZ, warhead, self.owner()));
        return sm.id;
    }

    /** (ux, uz): from the aim to the release point, in the coordinates of {@code aim}. */
    static void course(Ground ground, SimMissile sm, Vec3 aim, double ux, double uz) {
        sm.pos = ground.real(aim, aim.add(ux * OrbitalConfig.RELEASE_DISTANCE, 0.0, uz * OrbitalConfig.RELEASE_DISTANCE));
        sm.target = aim;
        sm.overshoot = OVERSHOOT;
    }

    public static double groundAt(ServerLevel level, double x, double z) {
        BlockPos at = BlockPos.containing(x, 0.0, z);
        if (!level.hasChunk(SectionPos.blockToSectionCoord(at.getX()), SectionPos.blockToSectionCoord(at.getZ()))) {
            return 96.0;
        }
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
    }
}
