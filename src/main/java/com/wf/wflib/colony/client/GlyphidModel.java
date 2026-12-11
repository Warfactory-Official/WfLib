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
import com.wf.wflib.core.api.WFLib;
import dev.engine_room.flywheel.api.material.DepthTest;
import dev.engine_room.flywheel.api.material.WriteMask;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.lib.material.CutoutShaders;
import dev.engine_room.flywheel.lib.material.SimpleMaterial;
import dev.engine_room.flywheel.lib.model.SimpleModel;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** {@code glyphid.glb}, wearing every caste at once. */
public final class GlyphidModel {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Texture {@code glyphid.glb} names; caste skins and the infestation substitute it. */
    private static final ResourceLocation BASE = texture("glyphid");
    private static final ResourceLocation INFESTATION = texture("glyphid_infestation");

    private static final Entry BODY = new Entry("body", variants(), model -> model.model());

    /**
     * Depth-equal, no depth write: vanilla's mob-decal trick. Same rig/pose => fragments land at the body's exact depth;
     * no blend/sort decision needed. glTF has no such material => imported meshes rewrapped.
     */
    private static final Entry INFESTED = new Entry("infested", List.of(Map.of(BASE, INFESTATION)), model -> new SimpleModel(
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

    /**
     * @param drawn  instancer model
     * @param armor  indexed by armour-bit combo; null at {@link EntityGlyphid#FULL_ARMOR}
     * @param pieces ragdoll show-only clips by {@link GlyphidPieces.Kind} ordinal
     */
    public record Skin(GemRenderGltfModel model, Model drawn, AnimationDrive walk, AnimationDrive bite,
                       GltfAnimation[] armor, GltfAnimation[] pieces) {

        /** @return null: all plates attached, no layer. */
        @Nullable
        public GltfAnimation armor(byte bits) {
            return armor[bits & EntityGlyphid.FULL_ARMOR];
        }

        /** Tile index for {@code instance.variant(...)}. */
        public VariantUv variant(GlyphidCaste caste) {
            return model.variant(caste.ordinal());
        }
    }

    /** @return null: mesh not yet loaded, or failed. */
    @Nullable
    public static Skin body() {
        return BODY.get();
    }

    /** @return null if it could not be loaded. Posed from the body's palette (same import => same layout). */
    @Nullable
    public static Skin infested() {
        return INFESTED.get();
    }

    /** {@code GlyphidCaste} order; grunt wears the base. */
    private static List<Map<ResourceLocation, ResourceLocation>> variants() {
        List<Map<ResourceLocation, ResourceLocation>> out = new ArrayList<>(GlyphidCaste.VALUES.length);
        for (GlyphidCaste caste : GlyphidCaste.VALUES) {
            out.add(caste.skin().equals(BASE) ? Map.of() : Map.of(BASE, caste.skin()));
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

        private Entry(String name, List<Map<ResourceLocation, ResourceLocation>> variants,
                      Function<GemRenderGltfModel, Model> drawn) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(WFLib.MODID, "rig/glyphid/" + name);
            this.handle = GemRenderModels.built(id, ignored -> load(id, variants));
            this.drawn = drawn;
        }

        /** Falls back to the base texture alone if the sheet will not stitch. */
        private static GemRenderGltfModel load(ResourceLocation id, List<Map<ResourceLocation, ResourceLocation>> variants)
                throws Exception {
            try {
                return GltfImporter.load(GlyphidRig.MESH, id, variants);
            } catch (IllegalArgumentException e) {
                LOGGER.error("Could not stitch the {} glyphid skins into one sheet, so every caste will wear {}. All of them "
                        + "have to be the same size.", variants.size(), BASE, e);
                return GltfImporter.load(GlyphidRig.MESH, id, List.of(variants.get(0)));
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
                    clips.armor(), GlyphidPieces.clips(model.layout().nodeTable()));
            skin = current;
            return current;
        }
    }
}
