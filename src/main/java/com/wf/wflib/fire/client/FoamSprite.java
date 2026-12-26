package com.wf.wflib.fire.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.mist.api.WFFluids;
import com.wf.wflib.mist.api.spray.SprayLook;
import com.wf.wflib.mist.api.spray.client.SprayLooks;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.util.Random;

/** Sprayed foam: a clump of shaded bubbles, painted on first use. */
final class FoamSprite {
    private static final ResourceLocation TEXTURE = Ids.of(WFLib.MODID, "spray/foam");
    private static final int N = 64;
    private static boolean painted;

    private FoamSprite() {
    }

    static void register() {
        SprayLooks.RESOLVERS.register(Ids.of(WFLib.MODID, "foam"), 10, (fluid, burning) -> {
            if (burning || fluid != WFFluids.FOAM.get()) {
                return null;
            }
            if (!painted) {
                painted = true;
                Minecraft.getInstance().getTextureManager().register(TEXTURE, new DynamicTexture(paint()));
            }
            return new SprayLook(0xFFFFFF, 0xDCE4EC, 1F, 0.15F, 0.3F, 1.7F, false, TEXTURE).shaded(SprayLook.Material.FOAM);
        });
    }

    private static NativeImage paint() {
        float[] alpha = new float[N * N], tone = new float[N * N];
        Random random = new Random(7);
        for (int k = 0; k < 11; k++) {
            double angle = random.nextDouble() * Math.PI * 2, out = random.nextDouble() * 15;
            float cx = (float) (N / 2 + Math.cos(angle) * out), cy = (float) (N / 2 + Math.sin(angle) * out);
            float radius = 6 + random.nextFloat() * 8;
            for (int i = 0; i < N * N; i++) {
                float dx = (i % N - cx) / radius, dy = (i / N - cy) / radius, d = (float) Math.sqrt(dx * dx + dy * dy);
                if (d >= 1) {
                    continue;
                }
                float a = 0.55F * (1 - Math.max(0, (d - 0.65F) / 0.35F));
                float lit = 0.9F - 0.1F * (dx + dy);
                float spot = 0.5F * (float) Math.exp(-14 * ((dx + 0.35) * (dx + 0.35) + (dy + 0.35) * (dy + 0.35)));
                float sum = a + alpha[i] * (1 - a);
                tone[i] = (Math.min(1, lit + spot) * a + tone[i] * alpha[i] * (1 - a)) / sum;
                alpha[i] = sum;
            }
        }
        NativeImage image = new NativeImage(N, N, true);
        for (int i = 0; i < N * N; i++) {
            image.setPixelRGBA(i % N, i / N, (int) (alpha[i] * 255) << 24 | (int) (tone[i] * 255) * 0x010101);
        }
        return image;
    }
}
