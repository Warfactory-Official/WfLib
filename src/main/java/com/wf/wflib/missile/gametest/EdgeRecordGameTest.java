package com.wf.wflib.missile.gametest;

import com.wf.wflib.platform.world.Levels;
import net.minecraft.world.entity.decoration.ArmorStand;
import com.wf.wflib.core.api.Ground;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.missile.api.MissileChunkLoader;
import com.wf.wflib.missile.api.MissileEntity;
import com.wf.wflib.missile.api.MissileModels;
import com.wf.wflib.missile.api.MissilePreset;
import com.wf.wflib.missile.api.SimMissile;
import com.wf.wflib.missile.api.SimMissileManager;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.sim.api.SimTier;
import com.wf.wflib.warhead.api.Warheads;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@PrefixGameTestTemplate(false)
public class EdgeRecordGameTest {

    private static final double FACE = 100_000.0;

    /** Edge at x = {@code at}; beyond it the ground goes on {@link #FACE} further along z, a quarter turned. */
    private record Folded(double at, Turn turn) implements Ground {
        @Override
        public Turn view(double fromX, double fromZ, double x, double z) {
            boolean here = there(fromZ);
            return here == there(z) ? Turn.NONE : here ? turn : turn.inverse();
        }

        private boolean there(double z) {
            return z > FACE / 2;
        }

        @Override
        public Turn leaving(double fromX, double fromZ, double x, double z) {
            return !there(fromZ) && x > at ? turn : Turn.NONE;
        }

        @Override
        public double edge(double fromX, double fromZ, double x, double z) {
            return 1.0;
        }

        @Override
        public Vec3 travel(double fromX, double y, double fromZ, double dx, double dz) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<AABB> areas(AABB box) {
            return List.of(box);
        }

        @Override
        public List<Turn> within(double x, double z, double reach) {
            return List.of(Turn.NONE);
        }
    }

    /** Past an edge a flying body is in the straight-on chunks until it is moved: they are held ahead of it too. */
    @GameTest(templateNamespace = WFLib.MODID, template = "empty", timeoutTicks = 100)
    public static void theChunksStraightOnPastAnEdgeAreHeldAhead(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 pos = new Vec3(-9000.5, 150.0, 9000.5);
        Ground ground = new Folded(pos.x + 8.0, new Turn(0, -1, 1, 0, 0.0, FACE));
        Entity flier = new ArmorStand(level, pos.x, pos.y, pos.z);
        MissileChunkLoader loader = new MissileChunkLoader();
        loader.update(ground, flier, level, pos, new Vec3(1.0, 0.0, 0.0), true);
        boolean held = loader.holds(Levels.chunkKey(Mth.floor(pos.x + 56.0) >> 4, Mth.floor(pos.z) >> 4));
        loader.releaseAll(flier, level);
        helper.assertTrue(held, "the fan skipped the chunks past the edge");
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", timeoutTicks = 20)
    public static void aRecordComesBackHeadingTheWayItsGroundTurned(GameTestHelper helper) {
        Ground ground = new Folded(50.0, new Turn(0, -1, 1, 0, 0.0, FACE));
        MissilePreset preset = MissilePreset.builder(Ids.of(WFLib.MODID, "test_edge_record"), MissileModels.rl("atgm"),
                Warheads.rl("inert")).cruiseSpeed(4.0).build();
        MissileEntity missile = preset.build(helper.getLevel(), ground.real(Vec3.ZERO, new Vec3(900, 100, 0)));
        missile.moveTo(0.0, 100.0, 0.0, -90.0f, 0.0f);
        missile.setDeltaMovement(4.0, 0.0, 0.0);
        SimMissile sm = SimMissile.fromEntity(missile);
        long now = sm.lastGameTime;
        SimTier<SimMissile> tier = new SimTier<>(SimMissileManager.KIND, null);
        tier.ground(ground);
        tier.passRecords().add(sm);
        for (int t = 1; t <= 50; t++) {
            SimMissileManager.KIND.advance(tier, now + t);
        }
        MissileEntity back = SimMissile.load(sm.save()).toEntity(helper.getLevel(), sm.pos);
        helper.assertTrue(sm.pos.distanceTo(new Vec3(0, 100, FACE + 200)) < 1e-6, "record at " + sm.pos);
        helper.assertTrue(back.getDeltaMovement().distanceTo(new Vec3(0, 0, 4)) < 1e-6, "motion " + back.getDeltaMovement());
        helper.assertTrue(Math.abs(back.getYRot()) < 1e-3, "yaw " + back.getYRot());
        helper.succeed();
    }
}
