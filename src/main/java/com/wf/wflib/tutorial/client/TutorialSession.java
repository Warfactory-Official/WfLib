package com.wf.wflib.tutorial.client;

import com.wf.gemrender.asset.GemRenderModels;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.direct.DirectPass;
import com.wf.gemrender.direct.DirectRenderer;
import com.wf.gemrender.direct.DrawLook;
import com.wf.gemrender.direct.TextureSlots;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.texture.VariantUv;
import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.wflib.pda.api.client.PdaThemeState.Token;
import com.wf.wflib.platform.gfx.ItemDraw;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.item.Stacks;
import com.wf.wflib.platform.stage.StageLevel;
import com.wf.wflib.platform.stage.StagePicture;
import com.wf.wflib.platform.stage.StageSound;
import com.wf.wflib.tutorial.CameraTrack;
import com.wf.wflib.tutorial.Playback;
import com.wf.wflib.tutorial.Script;
import com.wf.wflib.tutorial.StageCamera;
import com.wf.wflib.tutorial.api.Tutorials;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** One open tutorial: playback, scene, picture. Drawn only in frames a player asked for it. Render thread. */
public final class TutorialSession {
    private static final int IDLE_FRAMES = 120;
    /** Longest gap between two pictures of a PDA at rest, and then some. */
    private static final long EMBEDDED_NANOS = 150_000_000;
    private static final double MAX_FRAME_SECONDS = 0.25;
    private static final int MAX_TICKS = 5;
    /** Supersampling while the picture stays under this many pixels. */
    private static final int SUPERSAMPLED_PIXELS = 2600 * 1463;
    private static final float DROP_HEIGHT = 1.5f;
    /** Renderers cache poses by (tick, partial): on a stopped clock a model still loading at first would never appear. */
    private static final float PAUSED_JITTER = 1e-4f;

    private static final Map<ResourceLocation, TutorialSession> OPEN = new HashMap<>();

    public final Playback playback;
    final StageCamera camera = new StageCamera();
    private final Script script;
    private final float[] view = new float[CameraTrack.SIZE];
    private final float[] at = new float[4];
    private final List<Script.Placement> falling = new ArrayList<>();
    private final Map<Script.Actor, Entity> entities = new IdentityHashMap<>();
    private final Map<Script.Sound, StageSound> sounds = new IdentityHashMap<>();
    private final Map<Script.Actor, ItemStack> items = new IdentityHashMap<>();
    private final Map<Script.Actor, ModelCache.Handle<GemRenderGltfModel>> models = new IdentityHashMap<>();
    private StageLevel level;
    private StagePicture picture;
    private int applied;
    private double appliedTime;
    private int wantedWidth;
    private int idle;
    private long lastNanos;
    private int heardJumps;
    private double heard;
    private long embeddedNanos;
    private boolean jitter;

    private TutorialSession(Script script) {
        this.script = script;
        this.playback = new Playback(script);
    }

    @Nullable
    public static TutorialSession of(ResourceLocation id) {
        Script script = Tutorials.get(id);
        return script == null ? null : OPEN.computeIfAbsent(id, k -> new TutorialSession(script));
    }

    /** Ask for the next frame's picture, {@code width} px wide. @return GL texture, 0 until drawn */
    int request(int width) {
        wantedWidth = Math.max(wantedWidth, width);
        return picture == null ? 0 : picture.texture();
    }

    /** Starts or pauses; only one tutorial plays at a time. */
    void toggle() {
        boolean was = playback.playing();
        OPEN.values().forEach(s -> s.playback.pause());
        if (!was) {
            playback.toggle();
        }
    }

    static void frame() {
        for (TutorialSession s : OPEN.values()) {
            if (s.wantedWidth > 0) {
                s.draw();
                s.wantedWidth = 0;
                s.idle = 0;
            } else if (s.idle == 0) {
                s.idle = 1;
                s.silence();
                s.lastNanos = 0;
            } else if (++s.idle == IDLE_FRAMES) {
                s.release();
            }
        }
    }

    static void closeAll() {
        TutorialPip.close();
        OPEN.values().forEach(TutorialSession::release);
        OPEN.clear();
    }

    private void release() {
        silence();
        if (level != null) {
            level.close();
        }
        if (picture != null) {
            picture.close();
            picture = null;
        }
        level = null;
        falling.clear();
        entities.clear();
        items.clear();
        models.clear();
        lastNanos = 0;
    }

    private void draw() {
        if (level == null) {
            level = StageLevel.create();
            if (level == null) {
                return;
            }
            picture = new StagePicture();
            applied = 0;
            appliedTime = 0;
        }
        long now = System.nanoTime();
        if (lastNanos != 0) {
            playback.advance(Math.min(MAX_FRAME_SECONDS, (now - lastNanos) * 1e-9));
        }
        lastNanos = now;
        double time = playback.shown();
        build(time);
        sounds(time);
        playback.view(view);
        camera.set(view, script, StagePicture.NEAR, StagePicture.far());

        int width = wantedWidth * (wantedWidth * 2L * wantedWidth * 2 / Tutorials.ASPECT <= SUPERSAMPLED_PIXELS ? 2 : 1);
        float partial = (float) (time - Math.floor(time));
        jitter = !jitter;
        if (!playback.running() && jitter) {
            partial += partial < 0.5f ? PAUSED_JITTER : -PAUSED_JITTER;
        }
        List<StagePicture.Falling> drops = new ArrayList<>(falling.size());
        for (Script.Placement p : falling) {
            float left = 1 - (float) Math.clamp((time - p.time()) / Script.DROP, 0, 1);
            drops.add(new StagePicture.Falling(new BlockPos(p.x(), p.y(), p.z()), left * left * DROP_HEIGHT));
        }
        picture.draw(level, width, Math.max(1, Math.round(width / Tutorials.ASPECT)), Token.FIELD.argb(), camera.view,
                camera.projection, partial, drops, entities(time), (pose, buffers) -> actors(time, pose, buffers));
    }

    /** Blocks as of {@code time}: forward from the last frame, from scratch when going back. */
    private void build(double time) {
        if (time < appliedTime) {
            level.clear();
            falling.clear();
            applied = 0;
        }
        List<Script.Placement> all = script.placements();
        while (applied < all.size() && all.get(applied).time() <= time) {
            Script.Placement p = all.get(applied++);
            BlockPos pos = new BlockPos(p.x(), p.y(), p.z());
            falling.removeIf(f -> f.x() == p.x() && f.y() == p.y() && f.z() == p.z());
            level.put(pos, p.state(), p.nbt());
            boolean drops = p.drop() && time < p.time() + Script.DROP && !level.visualized(pos);
            level.hide(pos, drops);
            if (drops) {
                falling.add(p);
            }
        }
        falling.removeIf(p -> {
            boolean landed = time >= p.time() + Script.DROP;
            if (landed) {
                level.hide(new BlockPos(p.x(), p.y(), p.z()), false);
            }
            return landed;
        });
        int ticks = (int) (Math.floor(time) - Math.floor(appliedTime));
        if (playback.running() && ticks > 0) {
            List<Entity> ticking = new ArrayList<>();
            entities.forEach((actor, entity) -> {
                if (actor.ticks() && entity != null && actor.live(time)) {
                    ticking.add(entity);
                }
            });
            for (int i = Math.min(ticks, MAX_TICKS); i > 0; i--) {
                level.tick(ticking);
                walk(time);
            }
        }
        appliedTime = time;
    }

    /** Leg swing from the scripted speed. */
    private void walk(double time) {
        entities.forEach((actor, entity) -> {
            if (entity instanceof LivingEntity living && !actor.ticks() && actor.live(time)) {
                actor.at(time - 1, at);
                float x = at[0], z = at[2];
                actor.at(time, at);
                living.walkAnimation.update(Math.min(1, (float) Math.hypot(at[0] - x, at[2] - z) * 4), 0.4f);
            }
        });
    }

    /** One-shots fire as the clock passes them, loops run while live; a jump, a pause or an unseen picture ends both. */
    private void sounds(double time) {
        if (heardJumps != playback.jumps()) {
            heardJumps = playback.jumps();
            heard = playback.jumpedTo() - 1e-6;
            silence();
        }
        if (!playback.running()) {
            if (!playback.ended()) {
                silence();
            }
            return;
        }
        for (Script.Sound s : script.sounds()) {
            boolean starts = s.loop() ? time >= s.start() && time < s.end() && !sounds.containsKey(s)
                    : s.start() > heard && s.start() <= time;
            if (starts) {
                sounds.put(s, StageSound.start(Ids.parse(s.id()), s.volume(), s.pitch(), s.loop()));
            } else if (s.loop() && time >= s.end() && sounds.containsKey(s)) {
                sounds.remove(s).stop();
            }
        }
        heard = time;
    }

    private void silence() {
        sounds.values().forEach(StageSound::stop);
        sounds.clear();
    }

    /** The raised PDA's player showed this frame. */
    void embedded() {
        embeddedNanos = System.nanoTime();
    }

    boolean embeddedNow() {
        return System.nanoTime() - embeddedNanos < EMBEDDED_NANOS;
    }

    private void actors(double time, PoseStack pose, MultiBufferSource buffers) {
        for (Script.Actor actor : script.actors()) {
            if (!actor.live(time)) {
                continue;
            }
            actor.at(time, at);
            switch (actor.kind()) {
                case ENTITY -> {
                }
                case ITEM -> {
                    ItemStack stack = items.computeIfAbsent(actor, a -> Stacks.of(BuiltInRegistries.ITEM.get(Ids.parse(a.value()))));
                    pose.pushPose();
                    place(actor, pose);
                    ItemDraw.fixed(stack, pose, buffers, StagePicture.FULL_BRIGHT);
                    pose.popPose();
                }
                case MODEL -> {
                    GemRenderGltfModel model = models.computeIfAbsent(actor, a -> GemRenderModels.handle(Ids.parse(a.value()))).get();
                    if (model != null) {
                        pose.pushPose();
                        place(actor, pose);
                        DirectRenderer.submit(model, null, 0, new Matrix4f(pose.last().pose()), StagePicture.FULL_BRIGHT,
                                OverlayTexture.NO_OVERLAY, 0xFFFFFFFF, DirectPass.LEVEL, VariantUv.NONE, TextureSlots.NONE,
                                DrawLook.BODY);
                        pose.popPose();
                    }
                }
            }
        }
    }

    private void place(Script.Actor actor, PoseStack pose) {
        float yaw = (float) Math.toRadians(actor.facing() ? view[CameraTrack.YAW] + 180 : -at[3]);
        pose.translate(at[0], at[1], at[2]);
        pose.last().pose().rotateY(yaw);
        pose.last().normal().rotateY(yaw);
        pose.scale(actor.scale(), actor.scale(), actor.scale());
    }

    private List<Entity> entities(double time) {
        List<Entity> out = new ArrayList<>();
        for (Script.Actor actor : script.actors()) {
            if (actor.kind() != Script.Kind.ENTITY || !actor.live(time)) {
                continue;
            }
            if (!entities.containsKey(actor)) {
                entities.put(actor, level.entity(actor.value(), actor.nbt()));
            }
            Entity entity = entities.get(actor);
            if (entity != null) {
                actor.at(time, at);
                pose(entity, actor, (int) time);
                out.add(entity);
            }
        }
        return out;
    }

    /** Held exactly at the script's pose: old = current, no interpolation of its own. */
    private void pose(Entity entity, Script.Actor actor, int tick) {
        entity.setPos(at[0], at[1], at[2]);
        entity.setYRot(at[3]);
        entity.setOldPosAndRot();
        if (!actor.ticks()) {
            entity.tickCount = tick;
        }
        if (entity instanceof LivingEntity living) {
            living.yBodyRot = living.yBodyRotO = at[3];
            living.yHeadRot = living.yHeadRotO = at[3];
        }
    }
}
