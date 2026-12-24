package com.wf.wflib.colony.client;

import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.render.GemRenderInstance;
import com.wf.gemrender.render.GemRenderInstanceTypes;
import com.wf.gemrender.gltf.GltfAnimation;
import com.wf.gemrender.render.PoseCache;
import com.wf.gemrender.render.PoseLod;
import com.wf.wflib.colony.glyphid.GlyphidSkeleton;
import dev.engine_room.flywheel.api.visual.EffectVisual;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.lib.visual.AbstractVisual;
import dev.engine_room.flywheel.lib.visual.SimpleDynamicVisual;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;

/** Draws every glyphid corpse and severed part: one pooled instance per body, all on the live glyphid instancer. */
final class GlyphidCorpseVisual extends AbstractVisual implements SimpleDynamicVisual, EffectVisual<GlyphidCorpseEffect> {

    private static final double SINK_DEPTH = 0.6;

    private final List<GemRenderInstance> pool = new ArrayList<>();
    /** Reload replaces the model behind the skin => pool discarded. */
    private GlyphidModel.Skin skin;
    private int used;
    private final GltfAnimation[] layers = new GltfAnimation[2];
    private final float[] times = new float[2];
    private final Matrix4f matrix = new Matrix4f();
    private final Quaternionf rotation = new Quaternionf();
    /** Body local -> unposed mesh, per body; scale applied per corpse. */
    private static final Matrix4f[] UNBIND = new Matrix4f[GlyphidSkeleton.BODIES];

    static {
        for (int i = 0; i < GlyphidSkeleton.BODIES; i++) {
            UNBIND[i] = new Matrix4f(new org.joml.Matrix4d(GlyphidSkeleton.PARTS[i].unposed()).invert());
        }
    }

    GlyphidCorpseVisual(VisualizationContext ctx, GlyphidCorpseEffect effect, float partialTick) {
        super(ctx, (Level) effect.level(), partialTick);
    }

    @Override
    public void beginFrame(Context context) {
        used = 0;
        GlyphidModel.Skin current = GlyphidModel.body();
        if (current != skin) {
            _delete();
            skin = current;
        }
        float alpha = context.partialTick();
        Vec3i origin = renderOrigin();
        Vec3 camera = context.camera().getPosition();
        for (GlyphidCorpse corpse : GlyphidCorpses.live()) {
            if (current != null && corpse.started()) {
                draw(corpse, alpha, origin, camera);
            }
        }
        for (int i = used; i < pool.size(); i++) {
            pool.get(i).setZeroTransform().setChanged();
        }
    }

    private void draw(GlyphidCorpse corpse, float alpha, Vec3i origin, Vec3 camera) {
        double sink = 0;
        int left = GlyphidCorpses.LIFE - corpse.age;
        if (left < GlyphidCorpses.SINK) {
            sink = SINK_DEPTH * corpse.scale * (GlyphidCorpses.SINK - left - alpha) / GlyphidCorpses.SINK;
        }
        double[] x = corpse.sim.x, q = corpse.sim.q, px = corpse.prevX, pq = corpse.prevQ;
        int lod = PoseLod.getInstance().levelAt(camera.distanceToSqr(x[0], x[1], x[2]));
        float s = (float) corpse.scale;
        for (int i = 0; i < corpse.bodies.length; i++) {
            int o = i * 3, r = i * 4, body = corpse.bodies[i];
            float wx = (float) (px[o] + (x[o] - px[o]) * alpha - origin.getX());
            float wy = (float) (px[o + 1] + (x[o + 1] - px[o + 1]) * alpha - sink - origin.getY());
            float wz = (float) (px[o + 2] + (x[o + 2] - px[o + 2]) * alpha - origin.getZ());
            double sign = pq[r] * q[r] + pq[r + 1] * q[r + 1] + pq[r + 2] * q[r + 2] + pq[r + 3] * q[r + 3] < 0 ? -1 : 1;
            rotation.set((float) (pq[r] + (q[r] * sign - pq[r]) * alpha), (float) (pq[r + 1] + (q[r + 1] * sign - pq[r + 1]) * alpha),
                    (float) (pq[r + 2] + (q[r + 2] * sign - pq[r + 2]) * alpha), (float) (pq[r + 3] + (q[r + 3] * sign - pq[r + 3]) * alpha))
                    .normalize();
            matrix.translation(wx, wy, wz).rotate(rotation).scale(s).mul(UNBIND[body]);

            GemRenderGltfModel model = skin.model();
            layers[0] = skin.pieces()[GlyphidPieces.of(body).ordinal()];
            layers[1] = skin.rig().armor(corpse.armor);
            PoseCache.Pose posed = PoseCache.getInstance().pose(model.layout(), model.bounds(), model.morphs(), layers, times, lod);
            GemRenderInstance instance = claim();
            instance.pose.set(matrix);
            instance.boneBase = posed.boneBase();
            instance.morphBase = posed.morphBase();
            instance.boneSphere.set(posed.sphere());
            instance.variant(skin.variant(corpse.caste));
            instance.light(corpse.light);
            instance.setChanged();
        }
    }

    private GemRenderInstance claim() {
        int slot = used++;
        if (slot < pool.size()) {
            return pool.get(slot);
        }
        GemRenderInstance instance = instancerProvider().instancer(GemRenderInstanceTypes.SKINNED, skin.drawn()).createInstance();
        instance.colorArgb(0xFFFFFFFF);
        pool.add(instance);
        return instance;
    }

    @Override
    protected void _delete() {
        for (GemRenderInstance instance : pool) {
            instance.delete();
        }
        pool.clear();
        used = 0;
    }
}
