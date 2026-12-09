package com.wf.wflib.armor.api.client;

import com.wf.gemrender.asset.GemRenderModels;
import com.wf.gemrender.asset.ModelCache;
import com.wf.gemrender.direct.ArmorAppearance;
import com.wf.gemrender.direct.ArmorAppearances;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.gemrender.gltf.NodeTable;
import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.armor.api.ArmorPieceItem;
import com.wf.wflib.armor.api.ArmorPreset;
import com.wf.wflib.nvg.api.NvgWorn;
import com.wf.wflib.nvg.api.client.NvgItemClient;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

import com.wf.wflib.skin.api.Skinnable;
import com.wf.wflib.skin.api.Skins;
import com.wf.wflib.skin.api.client.SkinModels;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.Nullable;

/**
 * No {@code model} on a preset => vanilla's humanoid armour model, untouched by GemRender. A rigged glTF piece is a
 * GemRender {@link ArmorAppearance} (registered with {@code ArmorAppearances}): vanilla's layers, trim and glint are
 * replaced; glint is GemRender's.
 */
public final class ArmorPieceClient {

    /** Skin overlay part covered by a glTF piece's node; overlay (0.25 px out) pokes through suits hugging the limb. */
    private static final int HAT = 1, JACKET = 2, LEFT_SLEEVE = 4, RIGHT_SLEEVE = 8, LEFT_PANTS = 16, RIGHT_PANTS = 32;
    private static final String[] NODES = {"head", "body", "left_arm", "right_arm", "left_leg", "right_leg"};

    /** Guarded edges: skin and nvg may be off. */
    private static final boolean SKIN = WFSystems.enabled("skin");
    private static final boolean NVG = WFSystems.enabled("nvg");

    private static final Map<ResourceLocation, GemRenderArmor> BY_MODEL = new ConcurrentHashMap<>();
    private static final Map<List<Object>, GemRenderArmor> BY_SKINS = new ConcurrentHashMap<>();
    /** Per-draw path: {@link #BY_SKINS} key = deep skin-list hash per call; valid while preset + skin list identical. */
    private static final Map<ArmorPieceItem, Resolved> BY_ITEM = new ConcurrentHashMap<>();

    private record Resolved(ArmorPreset preset, List<Skinnable.Skin> skins, @Nullable ArmorAppearance appearance) {
    }

    private ArmorPieceClient() {
    }

    /** Client setup: every plain {@link ArmorPieceItem} with a glTF model; subclasses (pack armour) register their own. */
    public static void registerAppearances() {
        for (Item item : BuiltInRegistries.ITEM) {
            if (item instanceof ArmorPieceItem armor && armor.getClass() == ArmorPieceItem.class) {
                ArmorAppearance appearance = of(armor.preset());
                if (appearance != null) {
                    ArmorAppearances.register(item, appearance);
                }
            }
        }
    }

    /** Null => no glTF model: vanilla armour. */
    @Nullable
    public static ArmorAppearance of(ArmorPreset preset) {
        ResourceLocation model = preset.model();
        return model == null ? null : BY_MODEL.computeIfAbsent(model, m -> new GemRenderArmor(
                List.of(GemRenderModels.armor(m)), preset.nvgMount()));
    }

    /** {@link #of(ArmorPreset)}, wearing the stack's skin when {@code piece} is {@link Skinnable}. */
    @Nullable
    public static ArmorAppearance of(ArmorPieceItem piece) {
        ArmorPreset preset = piece.preset();
        List<Skinnable.Skin> skins = SKIN && piece instanceof Skinnable s ? s.skins() : List.of();
        Resolved r = BY_ITEM.get(piece);
        if (r == null || r.preset != preset || r.skins != skins) {
            r = new Resolved(preset, skins, resolve(preset, skins));
            BY_ITEM.put(piece, r);
        }
        return r.appearance;
    }

    @Nullable
    private static ArmorAppearance resolve(ArmorPreset preset, List<Skinnable.Skin> skins) {
        if (preset.model() == null || skins.isEmpty()) {
            return of(preset);
        }
        return BY_SKINS.computeIfAbsent(List.of(preset.model(), skins, preset.nvgMount()), k -> new GemRenderArmor(
                SkinModels.armor(preset.model(), skins), preset.nvgMount()));
    }

    /** Worn piece's glTF; null = no glTF piece or not loaded yet. */
    @Nullable
    public static GemRenderGltfModel model(ItemStack stack) {
        return stack.getItem() instanceof ArmorPieceItem piece && piece.preset().model() != null
                && of(piece) instanceof GemRenderArmor armor ? armor.skin(stack).get() : null;
    }

    /** After vanilla's skin-customisation visibility: overlays under worn glTF pieces hidden. */
    @SubscribeEvent
    public static void hideCovered(RenderPlayerEvent.Pre e) {
        int covered = 0;
        for (ItemStack worn : e.getEntity().getArmorSlots()) {
            if (worn.getItem() instanceof ArmorPieceItem piece && piece.preset().model() != null
                    && of(piece) instanceof GemRenderArmor armor) {
                covered |= armor.covers();
            }
        }
        PlayerModel<?> m = e.getRenderer().getModel();
        m.hat.visible &= (covered & HAT) == 0;
        m.jacket.visible &= (covered & JACKET) == 0;
        m.leftSleeve.visible &= (covered & LEFT_SLEEVE) == 0;
        m.rightSleeve.visible &= (covered & RIGHT_SLEEVE) == 0;
        m.leftPants.visible &= (covered & LEFT_PANTS) == 0;
        m.rightPants.visible &= (covered & RIGHT_PANTS) == 0;
    }

    private static final class GemRenderArmor implements ArmorAppearance {

        /** Model i = {@link Skinnable} skin i; one when not skinned. */
        private final List<ModelCache.Handle<GemRenderGltfModel>> models;
        private final boolean nvgMount;
        /** {@link #NODES} bits; -1 = model not loaded yet. */
        private int covers = -1;

        private GemRenderArmor(List<ModelCache.Handle<GemRenderGltfModel>> models, boolean nvgMount) {
            this.models = models;
            this.nvgMount = nvgMount;
        }

        private ModelCache.Handle<GemRenderGltfModel> skin(ItemStack stack) {
            // Single model: Skins.index touches the item (cache miss per distinct piece, ~0.4 us).
            return models.size() == 1 || !SKIN ? models.getFirst() : models.get(Math.min(Skins.index(stack), models.size() - 1));
        }

        @Nullable
        @Override
        public GemRenderGltfModel model(@Nullable LivingEntity entity, ItemStack stack, EquipmentSlot slot) {
            return skin(stack).get();
        }

        @Override
        public void attachments(@Nullable LivingEntity entity, ItemStack stack, EquipmentSlot slot, Attachments out) {
            if (nvgMount && NVG) {
                NvgItemClient.attach(entity, NvgWorn.mounted(stack), out);
            }
        }

        int covers() {
            if (covers < 0) {
                GemRenderGltfModel m = models.getFirst().get();
                if (m == null) {
                    return 0;
                }
                NodeTable table = m.layout().nodeTable();
                int bits = 0;
                for (int i = 0; i < NODES.length; i++) {
                    if (table.slotOfName(NODES[i]) >= 0) {
                        bits |= 1 << i;
                    }
                }
                covers = bits;
            }
            return covers;
        }
    }
}
