package com.wf.wflib.warhead.api;

import com.wf.wflib.core.api.Ground;
import com.wf.wflib.compat.api.ClaimPolicy;
import com.wf.wflib.explosion.api.ExplosionAEF;
import com.wf.wflib.explosion.api.BlockAllocatorBlockEntities;
import com.wf.wflib.explosion.api.BlockProcessorEMP;
import com.wf.wflib.explosion.api.EMPCreator;
import net.minecraft.resources.ResourceLocation;
import com.wf.wflib.cam.api.Datalink;
import com.wf.wflib.recon.api.ReconConfig;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;

public final class EMPWarhead {

    public static final ResourceLocation ID = Ids.of(WFLib.MODID, "emp");

    private static final int RADIUS = 48;
    private static final int CHARGE_LOCK_SECONDS = 10;
    private static final boolean DRAIN_ENERGY = true;
    private static final boolean PAUSE_WORK = true;
    private static final boolean BREAK_MAINTENANCE = true;

    private EMPWarhead() {
    }

    public static void detonate(WarheadCarrier source, Vec3 pos) {
        pulse(source.level(), pos, RADIUS, CHARGE_LOCK_SECONDS);
    }

    /** This warhead's EMP with another {@code radius} and charge lock. */
    public static void pulse(Level level, Vec3 pos, int radius, int chargeLockSeconds) {
        if (level.isClientSide) {
            return;
        }

        ExplosionAEF emp = new ExplosionAEF(level, pos.x, pos.y, pos.z, radius);
        emp.setBlockAllocator(new BlockAllocatorBlockEntities(radius));
        emp.setBlockProcessor(new BlockProcessorEMP(chargeLockSeconds, DRAIN_ENERGY, PAUSE_WORK, BREAK_MAINTENANCE));
        emp.bypassClaims(!ClaimPolicy.empRespectsClaims());
        emp.explode();

        EMPCreator.compose(level, pos.x, pos.y, pos.z, radius);
        Ground ground = Ground.of(level);
        for (AABB area : ground.areas(new AABB(pos, pos).inflate(radius))) {
            for (Entity e : level.getEntities((Entity) null, area,
                    e -> !(e instanceof Player) && ground.distanceSq(pos, e.position()) <= radius * radius)) {
                Datalink.jam(e, ReconConfig.get().empTicks());
            }
        }
    }
}
