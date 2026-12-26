package com.wf.wflib.build.plan.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.ui.api.BorrowedTexture;
import com.wf.wflib.view.api.ArmViewPose;
import com.wf.wflib.view.api.PlayerArms;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/**
 * {@link BlueprintScreen} on a scroll in both hands: painted into a texture, unrolled between two rods. Open = square
 * to the eye, 1 sheet unit = 1 GUI px, over the screen's own widget positions => vanilla mouse input fits.
 */
public final class BlueprintSheet {
    /** Paper past each side of the screen's content; stays on the rolls. */
    static final int TAIL = 36;

    private static final float OPEN_STEP = 1 / 15f;
    private static final float CLOSE_STEP = 1 / 9f;
    /** Shares of the opening: scroll fully up, unrolling starts. */
    private static final float RAISED_AT = 0.45f;
    private static final float UNROLL_AT = 0.3f;

    /** View space, m. */
    private static final float DISTANCE = 0.45f;
    private static final float DROP = 0.4f;
    private static final float TILT = -55;

    /** Sheet units (GUI px). */
    private static final float CORE = 4.5f;
    private static final float THICKNESS = 3;
    /** Fist centre off the roll's side: outward keeps it off the buttons. */
    private static final float GRIP_OUT = 9;
    private static final float GRIP_DOWN = 34;
    private static final int ROLL_STEPS = 40;
    /** Past the paper's real end: a full turn hides the inside. */
    private static final float ROLL_ANGLE = 2.4f * Mth.PI;
    private static final int SIDES = 16;
    private static final float BACK_TILE = 128;

    private static final int STEEL = 0xFF70747E;
    private static final int DARK = 0xFF3A3D45;
    private static final int ACCENT = 0xFFA4281D;
    private static final int LAYER = 0xFFC3CEDC;
    private static final int GAP = 0xFF4A5E80;
    /** End piece from the paper outward: height, radius, colour of the face up to the next point. */
    private static final float[] END_Y = {0.4f, 0.4f, 2.4f, 3.4f, 3.4f, 5.6f, 5.6f, 6.2f, 8, 8.6f, 8.6f, 9.8f, 9.8f, 11, 14, 15.4f, 15.4f};
    private static final float[] END_R = {3, 9, 9, 8, 3.2f, 3.2f, 4.8f, 5.4f, 5.4f, 4.8f, 3.2f, 3.2f, 4.6f, 6, 6, 4.4f, 0};
    private static final int[] END_COLOR = {STEEL, STEEL, STEEL, STEEL, DARK, ACCENT, ACCENT, ACCENT, ACCENT, ACCENT, DARK, STEEL, STEEL, STEEL, STEEL, STEEL};
    private static final int MIN_BLOCK_LIGHT = 12;
    private static final Vector3f LAMP = new Vector3f(-0.35f, 0.55f, 0.76f).normalize();
    private static final Vector3f GLINT = new Vector3f(LAMP).add(0, 0, 1).normalize();
    private static final ResourceLocation BACK = Ids.of(WFLib.MODID, "textures/gui/blueprint_back.png");
    private static final ResourceLocation WHITE = Ids.of("minecraft", "textures/misc/white.png");

    private static final BorrowedTexture TEXTURE = new BorrowedTexture(Ids.of(WFLib.MODID, "blueprint_sheet"));
    private static final Matrix4f VIEW = new Matrix4f();
    private static final Matrix4f LOCAL = new Matrix4f();
    private static final Matrix4f POSE = new Matrix4f();
    private static final Matrix4f UPPER = new Matrix4f();
    private static final Matrix4f LOWER = new Matrix4f();
    private static final Vector3f WRIST = new Vector3f();
    private static final Vector3f SHOULDER = new Vector3f();
    private static final Vector3f ELBOW = new Vector3f();

    private static TextureTarget target;
    private static float open;
    private static float openO;
    private static boolean held;
    /** Hand pass drew the sheet since the last frame began. */
    private static boolean drawn;
    /** Screen centre of the paper from the window's, GUI px, +Y up. */
    private static float centreY;

    private BlueprintSheet() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, BlueprintSheet::onTick);
        NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Pre.class, BlueprintSheet::onFrame);
        NeoForge.EVENT_BUS.addListener(RenderGuiLayerEvent.Pre.class, BlueprintSheet::onGuiLayer);
        NeoForge.EVENT_BUS.addListener(RenderHandEvent.class, BlueprintSheet::onRenderHand);
    }

    static boolean drawn() {
        return drawn;
    }

    static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        boolean reading = mc.screen instanceof BlueprintScreen;
        openO = open;
        if (mc.player == null) {
            open = openO = 0;
        } else {
            open = reading ? Math.min(1, open + OPEN_STEP) : Math.max(0, open - CLOSE_STEP);
        }
        if (reading != held) {
            held = reading;
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, reading ? 0.75f : 0.95f));
        }
        if (open == 0 && !reading && target != null) {
            target.destroyBuffers();
            target = null;
        }
    }

    static void onFrame(RenderFrameEvent.Pre event) {
        drawn = false;
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof BlueprintScreen screen)) {
            return;
        }
        int scale = (int) mc.getWindow().getGuiScale();
        int width = BlueprintScreen.WIDTH + 2 * TAIL;
        int height = BlueprintScreen.HEIGHT;
        if (target == null) {
            target = new TextureTarget(width * scale, height * scale, true, Minecraft.ON_OSX);
        } else if (target.width != width * scale) {
            target.resize(width * scale, height * scale, Minecraft.ON_OSX);
        }
        TEXTURE.adopt(target.getColorTextureId());
        int left = screen.left() - TAIL;
        int top = screen.top();
        centreY = screen.height / 2f - top - height / 2f;
        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);
        Matrix4f projection = RenderSystem.getProjectionMatrix();
        VertexSorting sorting = RenderSystem.getVertexSorting();
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(left, left + width, top + height, top, 1000, 21000),
                VertexSorting.ORTHOGRAPHIC_Z);
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.translation(0, 0, -11000);
        RenderSystem.applyModelViewMatrix();
        Lighting.setupFor3DItems();
        GuiGraphics graphics = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
        int mouseX = (int) (mc.mouseHandler.xpos() * mc.getWindow().getGuiScaledWidth() / mc.getWindow().getScreenWidth());
        int mouseY = (int) (mc.mouseHandler.ypos() * mc.getWindow().getGuiScaledHeight() / mc.getWindow().getScreenHeight());
        try {
            screen.paint(graphics, mouseX, mouseY, event.getPartialTick().getGameTimeDeltaPartialTick(false));
            graphics.flush();
            // GUI blending overwrites alpha with the source's.
            RenderSystem.colorMask(false, false, false, true);
            RenderSystem.clearColor(0, 0, 0, 1);
            RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);
            RenderSystem.colorMask(true, true, true, true);
        } finally {
            modelView.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(projection, sorting);
            mc.getMainRenderTarget().bindWrite(true);
        }
    }

    static void onGuiLayer(RenderGuiLayerEvent.Pre event) {
        if (open > 0 && event.getName().equals(VanillaGuiLayers.CROSSHAIR)) {
            event.setCanceled(true);
        }
    }

    static void onRenderHand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (target == null || player == null || mc.getCameraEntity() != player) {
            return;
        }
        event.setCanceled(true);
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        drawn = true;
        float t = Mth.lerp(event.getPartialTick(), openO, open);
        float up = smooth(t / RAISED_AT);
        float unrolled = smooth((t - UNROLL_AT) / (1 - UNROLL_AT));
        float unit = 2 * DISTANCE / (RenderSystem.getProjectionMatrix().m11() * mc.getWindow().getGuiScaledHeight());

        float paper = BlueprintScreen.WIDTH / 2f + TAIL;
        float shut = radius(paper) + 0.5f;
        float wide = BlueprintScreen.WIDTH / 2f + radius(TAIL) + 2;
        float half = Mth.lerp(unrolled, shut, wide);
        float radius = radius(paper - half);

        VIEW.set(event.getPoseStack().last().pose());
        LOCAL.translation(0, centreY * unit - DROP * (1 - up), -DISTANCE)
                .rotateX((float) Math.toRadians(TILT * (1 - up))).scale(unit);
        POSE.set(VIEW).mul(LOCAL);
        int packed = event.getPackedLight();
        int light = LightTexture.pack(Math.max(MIN_BLOCK_LIGHT, LightTexture.block(packed)), LightTexture.sky(packed));

        VertexConsumer front = event.getMultiBufferSource().getBuffer(RenderType.text(TEXTURE.location()));
        sheet(front, half, radius, paper, light);
        roll(front, half, radius, paper, true, light);
        roll(event.getMultiBufferSource().getBuffer(RenderType.text(BACK)), half, radius, paper, false, light);
        VertexConsumer plain = event.getMultiBufferSource().getBuffer(RenderType.text(WHITE));
        for (int side = -1; side <= 1; side += 2) {
            for (int end = -1; end <= 1; end += 2) {
                layers(plain, side * half, radius, end, light);
                endPiece(plain, side * half, radius, end, light);
            }
        }
        arms(player, half, radius, packed);
    }

    private static float smooth(float t) {
        float c = Math.clamp(t, 0, 1);
        return c * c * (3 - 2 * c);
    }

    /** Of a roll holding {@code length} of paper: same cross-section area. */
    private static float radius(float length) {
        return Mth.sqrt(CORE * CORE + length * THICKNESS / Mth.PI);
    }

    /** The flat part, shaded by the rolls: lamp from the left => the left one more. */
    private static void sheet(VertexConsumer out, float half, float radius, float paper, int light) {
        float left = Math.min(0, radius + 14 - half);
        float right = Math.max(0, half - radius - 7);
        int deep = scale(0xFFFFFFFF, 0.4f);
        int soft = scale(0xFFFFFFFF, 0.65f);
        flat(out, -half, radius - half, paper, deep, deep, light);
        flat(out, radius - half, left, paper, deep, 0xFFFFFFFF, light);
        flat(out, left, right, paper, 0xFFFFFFFF, 0xFFFFFFFF, light);
        flat(out, right, half - radius, paper, 0xFFFFFFFF, soft, light);
        flat(out, half - radius, half, paper, soft, soft, light);
    }

    private static void flat(VertexConsumer out, float from, float to, float paper, int a, int b, int light) {
        if (to > from) {
            strip(out, from, 0, from / (2 * paper) + 0.5f, to, 0, to / (2 * paper) + 0.5f, a, b, light);
        }
    }

    /** Both rolls curl toward the eye: outside = the paper's back. */
    private static void roll(VertexConsumer out, float half, float radius, float paper, boolean front, int light) {
        for (int side = -1; side <= 1; side += 2) {
            for (int i = 0; i < ROLL_STEPS; i++) {
                float a = ROLL_ANGLE * i / ROLL_STEPS;
                float b = ROLL_ANGLE * (i + 1) / ROLL_STEPS;
                float ra = radius - THICKNESS * a / Mth.TWO_PI;
                float rb = radius - THICKNESS * b / Mth.TWO_PI;
                float xa = side * (half + ra * Mth.sin(a));
                float xb = side * (half + rb * Mth.sin(b));
                float za = radius - ra * Mth.cos(a);
                float zb = radius - rb * Mth.cos(b);
                float sa = along(side * (half + radius * a), paper, front);
                float sb = along(side * (half + radius * b), paper, front);
                int ca = front ? shade(0xFFFFFFFF, -side * Mth.sin(a), Mth.cos(a)) : shade(0xFFFFFFFF, side * Mth.sin(a), -Mth.cos(a));
                int cb = front ? shade(0xFFFFFFFF, -side * Mth.sin(b), Mth.cos(b)) : shade(0xFFFFFFFF, side * Mth.sin(b), -Mth.cos(b));
                // Left to right along the front face, reversed for the back.
                if (side > 0 == front) {
                    strip(out, xa, za, sa, xb, zb, sb, ca, cb, light);
                } else {
                    strip(out, xb, zb, sb, xa, za, sa, cb, ca, light);
                }
            }
        }
    }

    private static float along(float at, float paper, boolean front) {
        return front ? at / (2 * paper) + 0.5f : at / BACK_TILE;
    }

    /** Full-height quad facing the side that sees {@code a} on its left. */
    private static void strip(VertexConsumer out, float xa, float za, float ua, float xb, float zb, float ub, int ca, int cb, int light) {
        float y = BlueprintScreen.HEIGHT / 2f;
        out.addVertex(POSE, xa, y, za).setColor(ca).setUv(ua, 1).setLight(light);
        out.addVertex(POSE, xa, -y, za).setColor(ca).setUv(ua, 0).setLight(light);
        out.addVertex(POSE, xb, -y, zb).setColor(cb).setUv(ub, 0).setLight(light);
        out.addVertex(POSE, xb, y, zb).setColor(cb).setUv(ub, 1).setLight(light);
    }

    /** Paper edges seen on the end of a roll. */
    private static void layers(VertexConsumer out, float x, float z, int end, int light) {
        float y = end * BlueprintScreen.HEIGHT / 2f;
        boolean paper = true;
        for (float r = z; r > CORE; r -= THICKNESS / 2, paper = !paper) {
            face(out, x, z, end, y, r, y, Math.max(CORE, r - THICKNESS / 2), paper ? LAYER : GAP, 0, light);
        }
    }

    private static void endPiece(VertexConsumer out, float x, float z, int end, int light) {
        float edge = BlueprintScreen.HEIGHT / 2f;
        for (int i = 0; i < END_COLOR.length; i++) {
            face(out, x, z, end, end * (edge + END_Y[i]), END_R[i], end * (edge + END_Y[i + 1]), END_R[i + 1], END_COLOR[i], 0.7f, light);
        }
    }

    /** Ring between two circles round the roll's axis, {@code 0} the nearer to the paper; {@code end} = 1 top, -1 bottom. */
    private static void face(VertexConsumer out, float x, float z, int end, float y0, float r0, float y1, float r1, int argb,
                             float gloss, int light) {
        float rise = Math.abs(y1 - y0);
        float length = Mth.sqrt(rise * rise + (r1 - r0) * (r1 - r0));
        float outward = rise / length;
        float up = end * (r0 - r1) / length;
        float low = end > 0 ? y0 : y1;
        float high = end > 0 ? y1 : y0;
        float rLow = end > 0 ? r0 : r1;
        float rHigh = end > 0 ? r1 : r0;
        for (int i = 0; i < SIDES; i++) {
            float a = Mth.TWO_PI * i / SIDES;
            float b = Mth.TWO_PI * (i + 1) / SIDES;
            float sa = Mth.sin(a);
            float ca = Mth.cos(a);
            float sb = Mth.sin(b);
            float cb = Mth.cos(b);
            int shadeA = shade(argb, outward * sa, up, outward * ca, gloss);
            int shadeB = shade(argb, outward * sb, up, outward * cb, gloss);
            out.addVertex(POSE, x + rHigh * sa, high, z + rHigh * ca).setColor(shadeA).setUv(0, 0).setLight(light);
            out.addVertex(POSE, x + rLow * sa, low, z + rLow * ca).setColor(shadeA).setUv(0, 1).setLight(light);
            out.addVertex(POSE, x + rLow * sb, low, z + rLow * cb).setColor(shadeB).setUv(1, 1).setLight(light);
            out.addVertex(POSE, x + rHigh * sb, high, z + rHigh * cb).setColor(shadeB).setUv(1, 0).setLight(light);
        }
    }

    /** Lamp fixed to the view: the sheet reads the same whichever way the player faces. */
    private static int shade(int argb, float nx, float nz) {
        float flat = LAMP.z;
        return scale(argb, 0.5f + 0.5f * Math.max(0, nx * LAMP.x + nz * LAMP.z) / flat);
    }

    private static int shade(int argb, float nx, float ny, float nz, float gloss) {
        int lit = scale(argb, 0.45f + 0.75f * Math.max(0, LAMP.dot(nx, ny, nz)));
        int glint = (int) (255 * gloss * Math.pow(Math.max(0, GLINT.dot(nx, ny, nz)), 20));
        return FastColor.ARGB32.color(255, Math.min(255, (lit >> 16 & 255) + glint), Math.min(255, (lit >> 8 & 255) + glint),
                Math.min(255, (lit & 255) + glint));
    }

    private static int scale(int argb, float f) {
        int r = Math.min(255, (int) ((argb >> 16 & 255) * f));
        int g = Math.min(255, (int) ((argb >> 8 & 255) * f));
        int b = Math.min(255, (int) ((argb & 255) * f));
        return argb & 0xFF000000 | r << 16 | g << 8 | b;
    }

    private static void arms(LocalPlayer player, float half, float radius, int light) {
        PlayerArms arms = PlayerArms.get();
        if (arms == null) {
            return;
        }
        for (int side = 0; side < 2; side++) {
            LOCAL.transformPosition((side == 0 ? 1 : -1) * (half + radius + GRIP_OUT), -GRIP_DOWN, radius, WRIST);
            ArmViewPose.shoulder(side == 1, SHOULDER);
            ArmViewPose.solve(WRIST, null, SHOULDER, side == 0 ? ArmViewPose.RIGHT_POLE : ArmViewPose.LEFT_POLE,
                    arms.lengths, UPPER, LOWER, ELBOW);
            arms.pose(side, UPPER, LOWER);
        }
        arms.submit(VIEW, light, 0xFFFFFFFF, player);
    }
}
