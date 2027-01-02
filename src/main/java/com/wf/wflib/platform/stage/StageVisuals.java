package com.wf.wflib.platform.stage;

import com.wf.wflib.platform.internal.StagePass;
import dev.engine_room.flywheel.api.backend.RenderContext;
import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import dev.engine_room.flywheel.impl.visualization.VisualizationEventHandler;
import dev.engine_room.flywheel.impl.visualization.VisualizationManagerImpl;
import dev.engine_room.flywheel.lib.visualization.VisualizationHelper;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/** Own Flywheel engine of a {@link StageLevel}: visuals of its block entities and shown entities. */
final class StageVisuals {
    private final StageLevel level;
    private final Eye eye = new Eye();
    private final Map<BlockEntity, BlockState> blockEntities = new IdentityHashMap<>();
    private final Map<Entity, Boolean> entities = new IdentityHashMap<>();
    private VisualizationManager manager;
    private Context context;

    StageVisuals(StageLevel level) {
        this.level = level;
    }

    /** False: backend off (shader pack) => everything through vanilla renderers. */
    boolean on() {
        return VisualizationManager.supportsVisualization(level);
    }

    boolean replaces(BlockEntity be) {
        return on() && VisualizationHelper.skipVanillaRender(be);
    }

    boolean replaces(Entity entity) {
        return on() && VisualizationHelper.skipVanillaRender(entity);
    }

    void tick() {
        if (on()) {
            VisualizationEventHandler.onClientTick(Minecraft.getInstance(), level);
        }
    }

    /** Starts the visuals' frame on Flywheel's workers; {@link #draw} waits for it. */
    void begin(Collection<Entity> shown, Matrix4f view, Matrix4f projection, float partial) {
        VisualizationManager now = VisualizationManager.get(level);
        if (now != manager) {
            manager = now;
            blockEntities.clear();
            entities.clear();
        }
        if (manager == null) {
            return;
        }
        Set<BlockEntity> present = Collections.newSetFromMap(new IdentityHashMap<>());
        for (BlockEntity be : level.shownBlockEntities()) {
            if (!VisualizationHelper.canVisualize(be)) {
                continue;
            }
            present.add(be);
            BlockState old = blockEntities.put(be, be.getBlockState());
            if (old != be.getBlockState()) {
                if (old != null) {
                    manager.blockEntities().queueRemove(be);
                }
                manager.blockEntities().queueAdd(be);
            }
        }
        blockEntities.keySet().removeIf(be -> {
            boolean gone = !present.contains(be);
            if (gone) {
                manager.blockEntities().queueRemove(be);
            }
            return gone;
        });
        for (Entity entity : shown) {
            if (VisualizationHelper.canVisualize(entity) && entities.put(entity, true) == null) {
                manager.entities().queueAdd(entity);
            }
        }
        entities.keySet().removeIf(entity -> {
            boolean gone = !shown.contains(entity);
            if (gone) {
                manager.entities().queueRemove(entity);
            }
            return gone;
        });
        eye.look(view);
        context = new Context(view, projection, eye, partial);
        manager.renderDispatcher().onStartLevelRender(context);
    }

    void draw() {
        if (manager == null) {
            return;
        }
        StagePass.visuals(manager);
        try {
            manager.renderDispatcher().afterEntities(context);
        } finally {
            StagePass.visuals(null);
        }
    }

    void delete() {
        VisualizationManagerImpl.reset(level);
        manager = null;
    }

    /** Never {@code setup}: {@code isInitialized()} false => no fluid / block lookup around it. */
    private static final class Eye extends Camera {
        private final Vector3f at = new Vector3f();
        private final Vector3f forward = new Vector3f();

        void look(Matrix4f view) {
            view.invertAffine(new Matrix4f()).getTranslation(at);
            view.positiveZ(forward).negate();
            setRotation((float) Math.toDegrees(Math.atan2(-forward.x, forward.z)),
                    (float) Math.toDegrees(-Math.asin(Math.clamp(forward.y, -1, 1))));
            setPosition(at.x, at.y, at.z);
        }
    }

    private static final class Context implements RenderContext {
        private final Matrix4f modelView;
        private final Matrix4f projection;
        private final Matrix4f viewProjection;
        private final Camera camera;
        private final float partial;

        /** Flywheel's matrices are camera-relative: rotation only. */
        Context(Matrix4f view, Matrix4f projection, Camera camera, float partial) {
            this.modelView = new Matrix4f(view).setTranslation(0, 0, 0);
            this.projection = new Matrix4f(projection);
            this.viewProjection = new Matrix4f(projection).mul(modelView);
            this.camera = camera;
            this.partial = partial;
        }

        @Override
        public LevelRenderer renderer() {
            return Minecraft.getInstance().levelRenderer;
        }

        @Override
        public ClientLevel level() {
            return Minecraft.getInstance().level;
        }

        @Override
        public RenderBuffers buffers() {
            return Minecraft.getInstance().renderBuffers();
        }

        @Override
        public Matrix4fc modelView() {
            return modelView;
        }

        @Override
        public Matrix4fc projection() {
            return projection;
        }

        @Override
        public Matrix4fc viewProjection() {
            return viewProjection;
        }

        @Override
        public Camera camera() {
            return camera;
        }

        @Override
        public float partialTick() {
            return partial;
        }
    }
}
