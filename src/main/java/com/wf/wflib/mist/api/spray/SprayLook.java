package com.wf.wflib.mist.api.spray;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * Billboard of one parcel at life fraction {@code p = age/maxAge}: colour, alpha, size (blocks, half-extent) lerp
 * {@code 0 -> 1} over p. {@code glow}: full bright, else lit by the block light at the parcel. {@code texture}: the
 * sprite of the billboard (null = the default speckle, {@code wflib:textures/particle/particle_base.png}); a texture
 * another mod registered with the texture manager (a runtime generated one is fine).
 */
public record SprayLook(int rgb0, int rgb1, float alpha0, float alpha1, float size0, float size1, boolean glow,
                        @Nullable ResourceLocation texture, Material material) {

    /**
     * Shaded per fragment by {@code wflib:spray_material} (no sprite needed): {@code FOAM} a clump of lit bubbles,
     * {@code DROPLET} a lensing drop with a rim and a glint, {@code GRAIN} hard grains. {@code NONE}, or a shader that did
     * not compile, draws {@code texture} / the default speckle.
     */
    public enum Material {
        NONE, FOAM, DROPLET, GRAIN
    }

    public SprayLook(int rgb0, int rgb1, float alpha0, float alpha1, float size0, float size1, boolean glow,
                     @Nullable ResourceLocation texture) {
        this(rgb0, rgb1, alpha0, alpha1, size0, size1, glow, texture, Material.NONE);
    }

    public SprayLook(int rgb0, int rgb1, float alpha0, float alpha1, float size0, float size1, boolean glow) {
        this(rgb0, rgb1, alpha0, alpha1, size0, size1, glow, null, Material.NONE);
    }

    public SprayLook shaded(Material m) {
        return new SprayLook(rgb0, rgb1, alpha0, alpha1, size0, size1, glow, texture, m);
    }

    public static final SprayLook FLAME = new SprayLook(0xFFE08A, 0xB02008, 0.9F, 0F, 0.2F, 1.4F, true);

    public static SprayLook drops(int rgb) {
        return new SprayLook(rgb, rgb, 0.85F, 0.5F, 0.1F, 0.3F, false);
    }

    public static SprayLook cloud(int rgb) {
        return new SprayLook(rgb, rgb, 0.5F, 0F, 0.4F, 3F, false);
    }
}
