package com.wf.wflib.colony.client;

import com.mojang.logging.LogUtils;
import com.wf.gemrender.asset.GemRenderModels;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.gltf.AnimationDrive;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.GltfAnimation;
import com.wf.gemrender.gltf.GltfImporter;
import com.wf.gemrender.texture.VariantUv;
import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.api.GlyphidCaste;
import com.wf.wflib.colony.api.GlyphidCastes;
import com.wf.wflib.core.api.WFLib;
import dev.engine_room.flywheel.api.material.DepthTest;
import dev.engine_room.flywheel.api.material.WriteMask;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.lib.material.CutoutShaders;
import dev.engine_room.flywheel.lib.material.SimpleMaterial;
import dev.engine_room.flywheel.lib.model.SimpleModel;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** {@code glyphid.glb}, wearing every loaded caste's skin at once; sheet rebuilt when the caste table brings new skins. */
public final class GlyphidModel {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Texture {@code glyphid.glb} names; caste skins and the infestation substitute it. */
    private static final ResourceLocation BASE = texture("glyphid");
    private static final ResourceLocation INFESTATION = texture("glyphid_infestation");

    /** Variant order: {@link #BASE} first, then each distinct caste skin in table order. */
    private static volatile List<ResourceLocation> skins = List.of(BASE);
    private static volatile Entry body = new Entry("body", List.of(BASE), model -> model.model());

    /**
     * Depth-equal, no depth write: vanilla's mob-decal trick. Same rig/pose => fragments land at the body's exact depth;
     * no blend/sort decision needed. glTF has no such material => imported meshes rewrapped.
     */
    private static final Entry INFESTED = new Entry("infested", List.of(INFESTATION), model -> new SimpleModel(
            model.model().meshes().stream().map(mesh -> new Model.ConfiguredMesh(SimpleMaterial.builderOf(mesh.material())
                    .cutout(CutoutShaders.ONE_TENTH)
                    .depthTest(DepthTest.EQUAL)
                    .writeMask(WriteMask.COLOR)
                    .build(), mesh.mesh())).toList()));

    private GlyphidModel() {
    }

    /** Eager init: lazy import would run on a flywheel task thread, mid-frame. */
    public static void init() {
        body();
        infested();
    }

    /** Caste table changed: new sheet if its skins differ. Main thread. */
    public static void reskin() {
        java.util.LinkedHashSet<ResourceLocation> next = new java.util.LinkedHashSet<>();
        next.add(BASE);
        for (GlyphidCaste caste : GlyphidCastes.all()) {
            next.add(caste.skin());
        }
        List<ResourceLocation> list = List.copyOf(next);
        if (list.equals(skins)) {
            return;
        }
        // TODO: superseded sheets stay in GemRender's model cache until the next resource reload.
        body = new Entry("body_" + Integer.toHexString(list.hashCode()), list, model -> model.model());
        skins = list;
        body();
    }

    /**
     * @param drawn  instancer model
     * @param armor  indexed by armour-bit combo; null at {@link EntityGlyphid#FULL_ARMOR}
     * @param pieces ragdoll show-only clips by {@link GlyphidPieces.Kind} ordinal
     */
    public record Skin(GemRenderGltfModel model, Model drawn, AnimationDrive walk, AnimationDrive bite,
                       GltfAnimation[] armor, GltfAnimation[] pieces, Map<Integer, GltfAnimation> lost,
                       List<ResourceLocation> skins) {

        /** @return null: all plates attached, no layer. */
        @Nullable
        public GltfAnimation armor(byte bits) {
            return armor[bits & EntityGlyphid.FULL_ARMOR];
        }

        /** Hides severed parts; null when none. Built on first use per mask. */
        @Nullable
        public GltfAnimation lost(int parts) {
            return parts == 0 ? null : lost.computeIfAbsent(parts, m -> GlyphidPieces.lost(model.layout().nodeTable(), m));
        }

        /** Tile for {@code instance.variant(...)}; a skin not on this sheet (table just swapped) wears the base. */
        public VariantUv variant(GlyphidCaste caste) {
            return model.variant(Math.max(skins.indexOf(caste.skin()), 0));
        }
    }

    /** @return null: mesh not yet loaded, or failed. */
    @Nullable
    public static Skin body() {
        return body.get();
    }

    /** @return null if it could not be loaded. Posed from the body's palette (same import => same layout). */
    @Nullable
    public static Skin infested() {
        return INFESTED.get();
    }

    /** Sheet variants: base texture substituted by each skin. */
    private static List<Map<ResourceLocation, ResourceLocation>> variants(List<ResourceLocation> skins) {
        List<Map<ResourceLocation, ResourceLocation>> out = new ArrayList<>(skins.size());
        for (ResourceLocation skin : skins) {
            out.add(skin.equals(BASE) ? Map.of() : Map.of(BASE, skin));
        }
        return List.copyOf(out);
    }

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(WFLib.MODID, "textures/entity/" + name + ".png");
    }

    private static final class Entry {

        private final ModelCache.Handle<GemRenderGltfModel> handle;
        private final Function<GemRenderGltfModel, Model> drawn;

        /** Volatile not synchronised: flywheel reads from several visual threads; a lost race just rebuilds once. */
        private volatile Skin skin;
        /** Skins on the loaded sheet, by variant. */
        private volatile List<ResourceLocation> stitched;

        private Entry(String name, List<ResourceLocation> skins, Function<GemRenderGltfModel, Model> drawn) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(WFLib.MODID, "rig/glyphid/" + name);
            this.stitched = skins;
            this.handle = GemRenderModels.built(id, ignored -> load(id, skins));
            this.drawn = drawn;
        }

        /** Skins missing from the resource packs are left off (that caste wears the first); unstitchable => first alone. */
        private GemRenderGltfModel load(ResourceLocation id, List<ResourceLocation> skins) throws Exception {
            List<ResourceLocation> present = new ArrayList<>(skins.size());
            for (ResourceLocation skin : skins) {
                if (Minecraft.getInstance().getResourceManager().getResource(skin).isPresent()) {
                    present.add(skin);
                } else {
                    LOGGER.error("Glyphid skin {} is in no resource pack; its castes wear {}", skin, skins.get(0));
                }
            }
            try {
                stitched = List.copyOf(present);
                return GltfImporter.load(GlyphidRig.MESH, id, variants(present));
            } catch (IllegalArgumentException e) {
                LOGGER.error("Could not stitch the {} glyphid skins into one sheet, so every caste will wear {}. All of them "
                        + "have to be the same size.", present.size(), present.get(0), e);
                stitched = List.of(present.get(0));
                return GltfImporter.load(GlyphidRig.MESH, id, variants(stitched));
            }
        }

        @Nullable
        private Skin get() {
            GemRenderGltfModel model = handle.get();
            if (model == null) {
                return null;
            }
            Skin current = skin;
            if (current != null && current.model() == model) {
                return current;
            }
            GlyphidRig.Clips clips = GlyphidRig.clips(model.layout().nodeTable());
            current = new Skin(model, drawn.apply(model),
                    AnimationDrive.cyclic(clips.walk(), (float) (Math.PI * 2.0)),
                    // BITE clip already spans 0..1.
                    AnimationDrive.ranged(clips.bite(), 0.0f, 1.0f),
                    clips.armor(), GlyphidPieces.clips(model.layout().nodeTable()),
                    new java.util.concurrent.ConcurrentHashMap<>(), stitched);
            skin = current;
            return current;
        }
    }
}
