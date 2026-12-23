package com.wf.wflib.ragdoll;

import com.wf.wflib.ragdoll.api.sim.Ragdoll;
import com.wf.wflib.ragdoll.api.sim.RagdollPose;
import com.wf.wflib.ragdoll.api.sim.Skeleton;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GetUpTest {

    private static final Ragdoll.World FLOOR = new Ragdoll.World() {
        private final double[] boxes = {-200, -1, -200, 200, 0, 200};

        @Override
        public int collect(double a, double b, double c, double d, double e, double f) {
            return 1;
        }

        @Override
        public double[] boxes() {
            return boxes;
        }
    };

    private static double[] axis(Ragdoll sim, int i, double x, double y, double z) {
        Vector3d v = new Quaterniond(sim.q[i * 4], sim.q[i * 4 + 1], sim.q[i * 4 + 2], sim.q[i * 4 + 3])
                .transform(new Vector3d(x, y, z));
        return new double[]{v.x, v.y, v.z};
    }

    /** Pushed over in 12 directions, seen in 8: every rest ends flat along the view, no limb jumps, none leaves the floor. */
    @Test
    void everyRestEndsProneAlongTheView() {
        fromEveryRest(false);
    }

    @Test
    void everyRestEndsOnItsFeetFacingTheView() {
        fromEveryRest(true);
    }

    private static void fromEveryRest(boolean stand) {
        Map<GetUp.Route, double[]> worst = new EnumMap<>(GetUp.Route.class);
        for (int push = 0; push < 360; push += 30) {
            Ragdoll rest = RagdollTest.standing(0);
            double a = Math.toRadians(push);
            rest.ram(1.2, -Math.sin(a) * 2.5, 0, Math.cos(a) * 2.5);
            for (int i = 0; i < 60; i++) {
                rest.step(FLOOR);
            }
            for (int view = 0; view < 360; view += 45) {
                Ragdoll sim = new Ragdoll(rest.skeleton);
                System.arraycopy(rest.x, 0, sim.x, 0, sim.x.length);
                System.arraycopy(rest.q, 0, sim.q, 0, sim.q.length);
                GetUp way = new GetUp(sim, view, stand);
                double[] w = worst.computeIfAbsent(way.route, k -> new double[6]);
                String label = way.route + " push " + push + " view " + view;
                double sx = sim.x[Skeleton.TORSO * 3], sz = sim.x[Skeleton.TORSO * 3 + 2];
                int ticks = 0;
                double[] was = sim.x.clone(), wasQ = sim.q.clone();
                while (way.left() > 0) {
                    way.step(sim, view, 0, FLOOR);
                    ticks++;
                    for (int i = 0; i < Skeleton.BODIES; i++) {
                        int o = i * 3, r = i * 4;
                        w[0] = Math.max(w[0], Math.sqrt(Math.pow(sim.x[o] - was[o], 2) + Math.pow(sim.x[o + 1] - was[o + 1], 2)
                                + Math.pow(sim.x[o + 2] - was[o + 2], 2)) * 20);
                        double dot = Math.abs(sim.q[r] * wasQ[r] + sim.q[r + 1] * wasQ[r + 1] + sim.q[r + 2] * wasQ[r + 2]
                                + sim.q[r + 3] * wasQ[r + 3]);
                        w[1] = Math.max(w[1], Math.toDegrees(2 * Math.acos(Math.min(1, dot))));
                    }
                    was = sim.x.clone();
                    wasQ = sim.q.clone();
                    w[2] = Math.max(w[2], Math.abs(sim.lowest()));
                    w[3] = Math.max(w[3], sim.x[1]);
                }
                w[4] = Math.max(w[4], Math.hypot(sim.x[Skeleton.TORSO * 3] - sx, sim.x[Skeleton.TORSO * 3 + 2] - sz));
                w[5] = Math.max(w[5], ticks);
                double[] crown = axis(sim, Skeleton.TORSO, 0, -1, 0), face = axis(sim, Skeleton.TORSO, 0, 0, -1);
                double yaw = Math.toRadians(view);
                double[] ahead = stand ? face : crown, down = stand ? new double[]{0, -crown[1]} : face;
                assertTrue(ahead[0] * -Math.sin(yaw) + ahead[2] * Math.cos(yaw) > 0.99, label + " off the view");
                assertTrue(down[1] < -0.99, label + (stand ? " not upright" : " not face down"));
                assertEquals(0, sim.lowest(), 0.02, label);
            }
        }
        worst.forEach((r, w) -> System.out.printf("GETUP " + (stand ? "stand " : "prone ") + "%s fastest %.1f m/s, turn %.0f deg/tick, floor off %.3f, head top %.2f, travel %.2f, %.0f ticks%n",
                r, w[0], w[1], w[2], w[3], w[4], w[5]));
        assertEquals(3, worst.size(), "a route never taken");
        worst.forEach((r, w) -> {
            assertTrue(w[1] < 40, r + " limb jumps " + w[1] + " deg in a tick");
            assertTrue(w[0] < 6, r + " limb at " + w[0] + " m/s");
            assertTrue(w[4] < 2.4, r + " slides " + w[4] + " m");
        });
    }

    @Test
    void aWallAheadStopsHeadAndTrunk() {
        double face = 0.6;
        Ragdoll.World room = new Ragdoll.World() {
            private final double[] boxes = {-200, -1, -200, 200, 0, 200, -200, 0, face, 200, 3, face + 1};

            @Override
            public int collect(double a, double b, double c, double d, double e, double f) {
                return 2;
            }

            @Override
            public double[] boxes() {
                return boxes;
            }
        };
        Ragdoll sim = RagdollTest.standing(0);
        sim.ram(1.2, 0, 0, -2.5);
        for (int i = 0; i < 60; i++) {
            sim.step(room);
        }
        GetUp way = new GetUp(sim, 0, false);
        assertEquals(GetUp.Route.SIT, way.route);
        while (way.left() > 0) {
            way.step(sim, 0, 0, room);
            GetUp.keepOut(sim, room);
            for (int i : new int[]{Skeleton.HEAD, Skeleton.TORSO, Skeleton.CHEST}) {
                assertTrue(sim.x[i * 3 + 2] < face - 0.2, "body " + i + " in the wall, z " + sim.x[i * 3 + 2]);
            }
        }
    }

    /** Half-block steps up along +z: legs and trunk end on a step, never in one. */
    @Test
    void onStepsTheFeetEndOnOne() {
        double[] boxes = new double[13 * 6];
        for (int i = 0; i < 13; i++) {
            System.arraycopy(new double[]{-9, -9, i - 6, 9, (i - 6) * 0.5, i == 12 ? 99 : i - 5}, 0, boxes, i * 6, 6);
        }
        Ragdoll.World steps = new Ragdoll.World() {
            @Override
            public int collect(double a, double b, double c, double d, double e, double f) {
                return 13;
            }

            @Override
            public double[] boxes() {
                return boxes;
            }
        };
        for (int view = 0; view < 360; view += 45) {
            Ragdoll sim = RagdollTest.standing(0);
            for (int i = 0; i < sim.x.length; i += 3) {
                sim.x[i + 2] += 0.5;
            }
            sim.ram(1.2, 0, 0, 1.5);
            for (int i = 0; i < 80; i++) {
                sim.step(steps);
            }
            GetUp way = new GetUp(sim, view, true);
            while (way.left() > 0) {
                double z = sim.x[Skeleton.TORSO * 3 + 2];
                way.step(sim, view, Math.floor(z) * 0.5, steps);
            }
            double low = sim.lowest(), z = sim.x[Skeleton.TORSO * 3 + 2];
            assertEquals(Math.rint(low * 2) / 2, low, 0.03, "view " + view + " between steps");
            assertTrue(low > Math.floor(z) * 0.5 - 0.03, "view " + view + " sunk to " + low + " at z " + z);
        }
    }

    /** Prone under AHF's lie tilt taken back out = standing in the same spot. */
    @Test
    void theProneTiltComesOutOfThePose() {
        double yaw = 35, a = Math.toRadians(yaw);
        Ragdoll sim = RagdollTest.standing(0);
        for (int i = 0; i < 60; i++) {
            sim.step(FLOOR);
        }
        GetUp way = new GetUp(sim, yaw, false);
        while (way.left() > 0) {
            way.step(sim, yaw, 0, FLOOR);
        }
        double[] at = way.spot(sim);
        RagdollPose lying = new RagdollPose(), up = new RagdollPose();
        lying.from(sim);
        up.untilt(lying, at[0], 0, at[1], yaw, Math.PI / 2, 0.3, -1);
        double[] chest = new double[3], torso = {up.x, up.y, up.z};
        up.bodyCentre(sim.skeleton, Skeleton.CHEST, chest);
        assertEquals(0, Math.hypot(chest[0] - torso[0], chest[2] - torso[2]), 0.02, "crown not overchest");
        assertEquals(0, Math.hypot(torso[0] - at[0], torso[2] - at[1]), 0.1, "off the feet");
        assertEquals(15 * Skeleton.S, torso[1], 0.1, "torso height");
        assertTrue(chest[1] > torso[1], "upside down");
    }
}
