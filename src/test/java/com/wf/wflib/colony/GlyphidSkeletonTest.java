package com.wf.wflib.colony;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.wf.wflib.colony.glyphid.GlyphidSkeleton;
import com.wf.wflib.geom.api.Glb;
import com.wf.wflib.ragdoll.api.sim.Ragdoll;
import com.wf.wflib.ragdoll.api.sim.Skeleton;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GlyphidSkeletonTest {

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

    /** Joint zero, mesh frame = world, lifted {@code y}. */
    private static Ragdoll rest(double scale, double y) {
        Ragdoll sim = new Ragdoll(GlyphidSkeleton.of(scale));
        Vector3d p = new Vector3d();
        Quaterniond q = new Quaterniond();
        for (int i = 0; i < GlyphidSkeleton.BODIES; i++) {
            Matrix4d f = new Matrix4d().translation(0, y, 0).scale(scale).mul(GlyphidSkeleton.PARTS[i].frame());
            f.getTranslation(p);
            GlyphidSkeleton.rotation(f, q);
            sim.x[i * 3] = p.x;
            sim.x[i * 3 + 1] = p.y;
            sim.x[i * 3 + 2] = p.z;
            sim.q[i * 4] = q.x;
            sim.q[i * 4 + 1] = q.y;
            sim.q[i * 4 + 2] = q.z;
            sim.q[i * 4 + 3] = q.w;
        }
        return sim;
    }

    private static double gap(Ragdoll sim, Skeleton.Joint j, double[] anchorA, double[] anchorB) {
        Vector3d a = new Quaterniond(sim.q[j.a * 4], sim.q[j.a * 4 + 1], sim.q[j.a * 4 + 2], sim.q[j.a * 4 + 3])
                .transform(new Vector3d(anchorA[0], anchorA[1], anchorA[2])).add(sim.x[j.a * 3], sim.x[j.a * 3 + 1], sim.x[j.a * 3 + 2]);
        Vector3d b = new Quaterniond(sim.q[j.b * 4], sim.q[j.b * 4 + 1], sim.q[j.b * 4 + 2], sim.q[j.b * 4 + 3])
                .transform(new Vector3d(anchorB[0], anchorB[1], anchorB[2])).add(sim.x[j.b * 3], sim.x[j.b * 3 + 1], sim.x[j.b * 3 + 2]);
        return a.distance(b);
    }

    @Test
    void jointZeroIsStressFree() {
        Ragdoll sim = rest(1.0, 2.0);
        sim.gravity = 0;
        double[] x0 = sim.x.clone(), q0 = sim.q.clone();
        sim.step(new Ragdoll.World() {
            @Override
            public int collect(double a, double b, double c, double d, double e, double f) {
                return 0;
            }

            @Override
            public double[] boxes() {
                return new double[0];
            }
        });
        double dx = 0, dq = 0;
        for (int i = 0; i < x0.length; i++) {
            dx = Math.max(dx, Math.abs(sim.x[i] - x0[i]));
        }
        for (int i = 0; i < q0.length; i++) {
            dq = Math.max(dq, Math.abs(sim.q[i] - q0[i]));
        }
        // Neutral pull only (weak, toward the death curl); limits and anchors exact.
        assertTrue(dx < 2.0e-3, "moved " + dx);
        assertTrue(dq < 2.0e-2, "turned " + dq);
    }

    @Test
    void droppedBodySettlesInOnePieceOnEveryScale() {
        for (double scale : new double[]{0.75, 1.0, 1.5, 2.0}) {
            Ragdoll sim = rest(scale, 1.0);
            sim.kick(1.5, 0, 0.5);
            int t = 0;
            for (; t < 400 && !sim.asleep; t++) {
                sim.step(FLOOR);
            }
            assertTrue(sim.asleep, "scale " + scale + " never settled");
            for (int i = 0; i < GlyphidSkeleton.BODIES; i++) {
                assertTrue(Double.isFinite(sim.x[i * 3 + 1]) && sim.x[i * 3 + 1] > -0.1 * scale,
                        "scale " + scale + " body " + i + " under floor: " + sim.x[i * 3 + 1]);
            }
            double worst = 0;
            Ragdoll ref = rest(scale, 0);
            for (int j = 0; j < GlyphidSkeleton.JOINTS; j++) {
                worst = Math.max(worst, jointGap(sim, j));
                assertEquals(0, jointGap(ref, j), 1.0e-9, "rest gap at joint " + j);
            }
            System.out.printf("[glyphid] scale %.2f settled in %d ticks, worst joint gap %.4f m%n", scale, t, worst);
            assertTrue(worst < 0.03 * scale, "scale " + scale + " joint opened " + worst);
        }
    }

    @Test
    void cutLegLeavesTheBody() {
        Ragdoll sim = rest(1.0, 1.0);
        int hip = GlyphidSkeleton.PARENT_JOINT[GlyphidSkeleton.LEG_UPPER];
        sim.cut[hip] = true;
        sim.v[GlyphidSkeleton.LEG_UPPER * 3] += 6;
        sim.v[GlyphidSkeleton.LEG_LOWER * 3] += 6;
        for (int t = 0; t < 20; t++) {
            sim.step(FLOOR);
        }
        assertTrue(jointGap(sim, hip) > 0.5, "leg stayed on: " + jointGap(sim, hip));
        int knee = GlyphidSkeleton.PARENT_JOINT[GlyphidSkeleton.LEG_LOWER];
        assertTrue(jointGap(sim, knee) < 0.03, "knee opened with the hip cut: " + jointGap(sim, knee));
    }

    private static double jointGap(Ragdoll sim, int j) {
        Skeleton.Joint joint = sim.skeleton.joints[j];
        return gap(sim, joint, joint.anchorA, joint.anchorB);
    }

    /** Collision boxes cover their mesh nodes (unposed): physics shape follows the art. */
    @Test
    void boxesCoverTheirMesh() throws IOException {
        Map<String, List<double[]>> nodes = glb(Path.of("src/main/resources/assets/wflib/models/entity/glyphid.glb"));
        Map<Integer, String[]> mesh = new HashMap<>();
        mesh.put(GlyphidSkeleton.THORAX, new String[]{"body_thorax", "armor_front"});
        mesh.put(GlyphidSkeleton.WAIST, new String[]{"body_waist"});
        mesh.put(GlyphidSkeleton.ABDOMEN, new String[]{"body_abdomen", "armor_left", "armor_right"});
        for (int i = 0; i < 6; i++) {
            String leg = (i < 3 ? "leg_l" : "leg_r") + i % 3;
            mesh.put(GlyphidSkeleton.LEG_UPPER + i, new String[]{leg + "_upper_mesh"});
            mesh.put(GlyphidSkeleton.LEG_LOWER + i, new String[]{leg + "_lower_mesh"});
        }
        for (int s = 0; s < 2; s++) {
            String arm = s == 0 ? "arm_l" : "arm_r";
            mesh.put(GlyphidSkeleton.ARM_UPPER + s, new String[]{arm + "_upper_mesh"});
            mesh.put(GlyphidSkeleton.ARM_MID + s, new String[]{arm + "_mid_mesh"});
            mesh.put(GlyphidSkeleton.ARM_LOWER + s, new String[]{arm + "_lower_mesh"});
        }
        for (int s = 0; s < 2; s++) {
            String wing = s == 0 ? "wing_l_" : "wing_r_";
            mesh.put(GlyphidSkeleton.WING + s, new String[]{wing + "fore_mesh", wing + "fore_tip_mesh", wing + "hind_mesh", wing + "hind_tip_mesh"});
        }
        for (var e : mesh.entrySet()) {
            GlyphidSkeleton.Part part = GlyphidSkeleton.PARTS[e.getKey()];
            Matrix4d inv = new Matrix4d(part.unposed()).invert();
            for (String n : e.getValue()) {
                for (double[] v : nodes.get(n)) {
                    Vector3d l = inv.transformPosition(new Vector3d(v[0], v[1], v[2]));
                    for (int k = 0; k < 3; k++) {
                        double c = k == 0 ? l.x : k == 1 ? l.y : l.z;
                        assertTrue(Math.abs(c) <= part.half()[k] + 0.02,
                                "body " + e.getKey() + " " + n + " vertex " + java.util.Arrays.toString(v) + " outside box on axis " + k + ": " + c);
                    }
                }
            }
        }
    }

    /** Mesh node -> vertices in rest model space. */
    private static Map<String, List<double[]>> glb(Path path) throws IOException {
        Glb glb = Glb.read(Files.readAllBytes(path), (uri, location) -> {
            throw new IOException("external buffer " + uri);
        });
        JsonArray nodes = Glb.array(glb.json(), "nodes");
        Matrix4f[] global = new Matrix4f[nodes.size()];
        for (JsonElement root : Glb.array(Glb.array(glb.json(), "scenes").get(0).getAsJsonObject(), "nodes")) {
            walk(nodes, root.getAsInt(), new Matrix4f(), global);
        }
        Map<String, List<double[]>> out = new HashMap<>();
        for (int i = 0; i < nodes.size(); i++) {
            JsonObject node = nodes.get(i).getAsJsonObject();
            if (!node.has("mesh")) {
                continue;
            }
            JsonObject attributes = Glb.array(Glb.array(glb.json(), "meshes").get(node.get("mesh").getAsInt()).getAsJsonObject(),
                    "primitives").get(0).getAsJsonObject().getAsJsonObject("attributes");
            float[] p = glb.floats(attributes.get("POSITION").getAsInt(), 3);
            List<double[]> vs = new ArrayList<>();
            for (int v = 0; v < p.length; v += 3) {
                org.joml.Vector3f w = global[i].transformPosition(new org.joml.Vector3f(p[v], p[v + 1], p[v + 2]));
                vs.add(new double[]{w.x, w.y, w.z});
            }
            out.put(node.get("name").getAsString(), vs);
        }
        return out;
    }

    private static void walk(JsonArray nodes, int i, Matrix4f parent, Matrix4f[] global) {
        JsonObject node = nodes.get(i).getAsJsonObject();
        global[i] = new Matrix4f(parent).mul(Glb.local(node));
        if (node.has("children")) {
            for (JsonElement c : node.getAsJsonArray("children")) {
                walk(nodes, c.getAsInt(), global[i], global);
            }
        }
    }
}
