package com.wf.wflib.carry.api.client;

import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.GltfMesh;
import com.wf.gemrender.gltf.MeshGeometry;
import com.wf.gemrender.gltf.skin.BoneAttributeCodec;
import dev.engine_room.flywheel.api.model.Model;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

/** Fist places on a load from its vertices, load frame ({@link CarryLook.Load}). */
public final class CarryGrips {
    /** Widest fist spacing, m: arms of the drawn body reach no further round a load at the waist. */
    public static final float SPAN = 0.95F;
    /** Fists from either end, share of the length. */
    private static final float INSET = 0.12F;
    /** Half length of load under a fist, m. */
    private static final float PALM = 0.05F;
    /** Fist centre above the underside, m. */
    private static final float WRAP = 0.03F;

    private CarryGrips() {
    }

    /** {@code model} posed by {@code palette}; {@code frame}: model -> load frame. First joint influence only. */
    public static CarryLook.Load load(GemRenderGltfModel model, Matrix4f[] palette, Matrix4fc frame, CarryLook.Body body) {
        int count = 0;
        for (Model.ConfiguredMesh mesh : model.model().meshes()) {
            count += mesh.mesh() instanceof GltfMesh g ? g.geometry().positions().length : 0;
        }
        float[] xyz = new float[count];
        Vector3f at = new Vector3f();
        int to = 0;
        for (Model.ConfiguredMesh mesh : model.model().meshes()) {
            if (mesh.mesh() instanceof GltfMesh g) {
                MeshGeometry geometry = g.geometry();
                float[] p = geometry.positions();
                for (int i = 0; i < p.length; i += 3) {
                    Matrix4f joint = palette[BoneAttributeCodec.unpackJoint(geometry.packedJoints(i / 3), 0)];
                    frame.transformPosition(joint.transformPosition(p[i], p[i + 1], p[i + 2], at));
                    xyz[to++] = at.x;
                    xyz[to++] = at.y;
                    xyz[to++] = at.z;
                }
            }
        }
        Vector3f front = new Vector3f(), rear = new Vector3f();
        of(xyz, front, rear);
        return new CarryLook.Load(front, rear, body);
    }

    /** {@code xyz}: vertices; {@code front} / {@code rear}: out. Spaced about the vertices' mean, as far apart as {@link #SPAN} and the ends allow. */
    public static void of(float[] xyz, Vector3f front, Vector3f rear) {
        float min = Float.MAX_VALUE, max = -Float.MAX_VALUE, sum = 0;
        for (int i = 2; i < xyz.length; i += 3) {
            min = Math.min(min, xyz[i]);
            max = Math.max(max, xyz[i]);
            sum += xyz[i];
        }
        float inset = (max - min) * INSET;
        float half = Math.min(SPAN, max - min - 2 * inset) / 2;
        // Short load: bounds equal but for rounding => Math.clamp throws.
        float mid = Math.max(min + inset + half, Math.min(max - inset - half, sum / (xyz.length / 3)));
        at(xyz, mid + half, front);
        at(xyz, mid - half, rear);
    }

    /** Under the load at {@code z}; slab widened until it holds a vertex. */
    private static void at(float[] xyz, float z, Vector3f out) {
        for (float palm = PALM; ; palm *= 2) {
            float right = -Float.MAX_VALUE, left = Float.MAX_VALUE, low = Float.MAX_VALUE;
            for (int i = 0; i < xyz.length; i += 3) {
                if (Math.abs(xyz[i + 2] - z) <= palm) {
                    right = Math.max(right, xyz[i]);
                    left = Math.min(left, xyz[i]);
                    low = Math.min(low, xyz[i + 1]);
                }
            }
            if (low < Float.MAX_VALUE) {
                out.set((left + right) / 2, low + WRAP, z);
                return;
            }
        }
    }
}
