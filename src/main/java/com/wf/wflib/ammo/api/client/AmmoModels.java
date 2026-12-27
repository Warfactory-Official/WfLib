package com.wf.wflib.ammo.api.client;

import com.wf.gemrender.asset.GemRenderModels;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.rig.RigBuilder;
import com.wf.gemrender.rig.RigGeometry;
import com.wf.gemrender.asset.ModelCache;
import com.wf.wflib.ammo.api.Ammo;
import com.wf.wflib.ammo.api.AmmoVariant;
import com.wf.wflib.ammo.api.Calibre;
import com.wf.wflib.ammo.api.CartridgeLook;
import com.wf.wflib.ammo.api.Casing;
import com.wf.wflib.ammo.api.CaseMaterial;
import com.wf.wflib.ammo.api.ProjectileLook;
import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.lib.material.SimpleMaterial;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.wf.wflib.ammo.client.AmmoMeshes;
import com.wf.wflib.ammo.client.AmmoPalette;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;

/**
 * GemRender models per variant: cartridge (item; caseless with a look model => that model) + spent case (one per
 * {@link #casingKey}) + projectile look (procedural or glTF) + motor flame.
 * Palette built at client setup from every registered colour; models built lazily by GemRender off-thread.
 */
public final class AmmoModels {
    static final ResourceLocation PALETTE = Ids.of(WFLib.MODID, "dynamic/ammo_palette");
    private static AmmoPalette palette;
    private static Material material;
    private static boolean anyTrail;
    private static boolean anySparks;
    private static final Map<ResourceLocation, ModelCache.Handle<GemRenderGltfModel>> CARTRIDGES = new HashMap<>();
    private static final Map<ResourceLocation, ModelCache.Handle<GemRenderGltfModel>> LOOKS = new HashMap<>();
    private static final Map<ResourceLocation, ModelCache.Handle<GemRenderGltfModel>> FLAMES = new HashMap<>();
    /** Variant -> casing key. */
    private static final Map<ResourceLocation, ResourceLocation> CASING_KEYS = new HashMap<>();
    /** Casing key -> model. */
    private static final Map<ResourceLocation, ModelCache.Handle<GemRenderGltfModel>> CASINGS = new HashMap<>();

    private AmmoModels() {
    }

    /** Render thread, after {@link Ammo#freeze}. */
    public static void init() {
        List<Integer> rgbs = new ArrayList<>();
        AmmoMeshes.colours().forEach(rgbs::add);
        for (CaseMaterial m : CaseMaterial.values()) {
            rgbs.add(m.rgb);
        }
        for (AmmoVariant v : Ammo.variants()) {
            AmmoMeshes.colours(Ammo.look(v.id()), Ammo.cartridgeLook(v.id())).forEach(rgbs::add);
        }
        palette = new AmmoPalette(rgbs);
        palette.upload(PALETTE);
        material = SimpleMaterial.builder().texture(PALETTE).mipmap(false).build();
        for (AmmoVariant v : Ammo.variants()) {
            Calibre c = Ammo.calibre(v.calibre());
            ProjectileLook look = Ammo.look(v.id());
            CartridgeLook cl = Ammo.cartridgeLook(v.id());
            anyTrail |= look.visible() && look.trail() && v.motor() == null;
            anySparks |= look.sparks();
            ResourceLocation carried = v.look().carried() != null ? v.look().carried() : look.model();
            CARTRIDGES.put(v.id(), carried != null && !c.hasCase() ? GemRenderModels.handle(carried)
                    : GemRenderModels.built(id(v.id(), "cartridge"),
                    id -> rig(id, AmmoMeshes.cartridge(c, look, cl, palette))));
            ResourceLocation spent = v.look().spent();
            if (spent != null) {
                CASING_KEYS.put(v.id(), spent);
                CASINGS.put(spent, GemRenderModels.handle(spent));
            } else if (c.casing() != Casing.NONE) {
                ResourceLocation key = AmmoMeshes.casingKey(c, cl);
                CASING_KEYS.put(v.id(), key);
                CASINGS.computeIfAbsent(key, k -> GemRenderModels.built(k,
                        id -> rig(id, AmmoMeshes.casing(c, cl, palette))));
            }
            LOOKS.put(v.id(), look.model() != null ? GemRenderModels.handle(look.model())
                    : GemRenderModels.built(id(v.id(), "projectile"),
                    id -> rig(id, AmmoMeshes.projectile(look, palette))));
            if (look.flame()) {
                FLAMES.put(v.id(), GemRenderModels.built(id(v.id(), "flame"), id -> rig(id, AmmoMeshes.flame(look,
                        palette))));
            }
        }
    }

    private static ResourceLocation id(ResourceLocation variant, String kind) {
        return Ids.of(WFLib.MODID, "ammo/" + kind + "/" + variant.getNamespace()
                + "/" + variant.getPath());
    }

    private static GemRenderGltfModel rig(ResourceLocation id, RigGeometry geometry) {
        RigBuilder rig = new RigBuilder(id.getPath());
        int body = rig.bone("body", RigBuilder.ROOT, 0, 0, 0);
        rig.table();
        rig.attach(body, geometry);
        return rig.build(material, Map.of());
    }

    /** Some entity-less (motorless) round draws a trail. */
    /** Some round draws magnesium sparks. */
    public static boolean anySparks() {
        return anySparks;
    }

    public static boolean anyTrail() {
        return anyTrail;
    }

    /** Null while building. */
    @Nullable
    public static GemRenderGltfModel cartridge(ResourceLocation variant) {
        ModelCache.Handle<GemRenderGltfModel> h = CARTRIDGES.get(variant);
        return h == null ? null : h.get();
    }

    /**
     * Spent case of {@code variant}, real size in blocks: base (primer) at the origin, mouth +Z, like
     * {@link #cartridge}. Null: unknown, {@link Casing#NONE}, still building.
     */
    @Nullable
    public static GemRenderGltfModel casing(ResourceLocation variant) {
        ResourceLocation key = CASING_KEYS.get(variant);
        return key == null ? null : CASINGS.get(key).get();
    }

    /** Shared by every variant with the same {@link #casing} model (pool / emitter key). Null: unknown or no case. */
    @Nullable
    public static ResourceLocation casingKey(ResourceLocation variant) {
        return CASING_KEYS.get(variant);
    }

    /**
     * {@code out} = model matrix taking the {@link #casing} mesh to centred on the origin, axis Y, mouth +Y (the frame
     * of {@code wflib:models/casing/*.gltf}; no scale). Unknown or no case => identity.
     */
    public static Matrix4f casingCentred(ResourceLocation variant, Matrix4f out) {
        Calibre c = cased(variant);
        return c == null ? out.identity() : out.rotationX((float) (-Math.PI / 2)).translate(0, 0,
                -(tube(variant) ? c.overallMm() : AmmoMeshes.casingLengthMm(c)) / 2000);
    }

    /** Resting radius of the spent case (rim), blocks; 0: unknown or no case. */
    public static float casingRadius(ResourceLocation variant) {
        Calibre c = cased(variant);
        return c == null ? 0 : Math.max(c.rimMm(), c.caseMm()) / 2000;
    }

    @Nullable
    private static Calibre cased(ResourceLocation variant) {
        AmmoVariant v = Ammo.variant(variant);
        Calibre c = v == null ? null : Ammo.calibre(v.calibre());
        return c == null || c.casing() == Casing.NONE && v.look().spent() == null ? null : c;
    }

    /** The spent case is a launch tube ({@code Override.spent}). */
    public static boolean tube(ResourceLocation variant) {
        AmmoVariant v = Ammo.variant(variant);
        return v != null && v.look().spent() != null;
    }

    /** Null while building or no flame. */
    @Nullable
    public static GemRenderGltfModel flame(ResourceLocation variant) {
        ModelCache.Handle<GemRenderGltfModel> h = FLAMES.get(variant);
        return h == null ? null : h.get();
    }

    @Nullable
    public static GemRenderGltfModel projectile(ResourceLocation variant) {
        ModelCache.Handle<GemRenderGltfModel> h = LOOKS.get(variant);
        return h == null ? null : h.get();
    }
}
