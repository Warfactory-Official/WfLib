package com.wf.wflib.ammo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.wf.gemrender.direct.GemRenderItemRenderer;
import com.wf.gemrender.direct.ItemAppearance;
import com.wf.gemrender.gltf.GemRenderGltfModel;
import com.wf.wflib.ammo.api.Ammo;
import com.wf.wflib.ammo.api.AmmoItems;
import com.wf.wflib.ammo.api.AmmoVariant;
import com.wf.wflib.ammo.api.Calibre;
import com.wf.wflib.ammo.api.CartridgeItem;
import com.wf.wflib.ammo.api.ProjectileLook;
import com.wf.wflib.fx.api.FlywheelEffectManager;
import com.wf.wflib.fx.api.InstancedTrailEffect;
import com.wf.wflib.round.api.client.ClientRounds;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import com.wf.wflib.ammo.api.client.AmmoModels;
import com.wf.wflib.core.api.WFLib;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

/** Cartridge item renderer (GemRender direct path) + trails behind entity-less rounds whose look has one. */
@EventBusSubscriber(modid = WFLib.MODID, value = Dist.CLIENT)
public final class AmmoClient {
    /** Cartridge longest side, item cell units. */
    static final float FILL = 0.9f;
    private static GemRenderItemRenderer renderer;
    /** Rounds with a trail (identity: adoption re-keys a round). */
    private static final Set<ClientRounds.Round> TRAILED =
            Collections.newSetFromMap(new IdentityHashMap<>());
    private static Set<ClientRounds.Round> liveNow = Set.of();
    /** Sparking rounds -> last flight (position, direction) for the burst where they end. */
    private static final Map<ClientRounds.Round, Vec3[]> SPARKED = new IdentityHashMap<>();
    private static MagnesiumSparks sparks;

    private AmmoClient() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(AmmoModels::init);
        NeoForge.EVENT_BUS.addListener(AmmoClient::onClientTick);
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(RegisterClientExtensionsEvent.class, event -> {
            var extensions = new IClientItemExtensions() {
                @Override
                public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                    return renderer();
                }
            };
            for (Item item : BuiltInRegistries.ITEM) {
                if (item instanceof CartridgeItem && !event.isItemRegistered(item)) {
                    event.registerItem(extensions, item);
                }
            }
        });
    }

    public static GemRenderItemRenderer renderer() {
        if (renderer == null) {
            renderer = new GemRenderItemRenderer(new Appearance());
        }
        return renderer;
    }

    /** Drawn length, blocks: whole round (rockets: the projectile). */
    static float length(Calibre c, ProjectileLook look) {
        return (c.hasCase() ? c.overallMm() : look.lengthMm()) * 0.001f;
    }

    private static final class Appearance implements ItemAppearance {
        @Nullable
        @Override
        public GemRenderGltfModel model(ItemStack stack, ItemDisplayContext context) {
            AmmoVariant v = AmmoItems.variantOf(stack);
            return v == null ? null : AmmoModels.cartridge(v.id());
        }

        /**
         * GUI / FIXED: nose up-right, longest side {@link #FILL} of the cell. Hands: same pose, true size. GROUND: true
         * size, lying (nose +Z). NONE: true size, nose +Z. Centred. Non-icon display scales in {@code cartridge.json} = 1.
         */
        @Override
        public void transform(ItemStack stack, ItemDisplayContext context, PoseStack pose) {
            AmmoVariant v = AmmoItems.variantOf(stack);
            Calibre c = Ammo.calibre(v.calibre());
            float l = length(c, Ammo.look(v.id()));
            if (context == ItemDisplayContext.NONE || context == ItemDisplayContext.GROUND) {
                pose.translate(0, 0, -l / 2);
                return;
            }
            pose.mulPose(Axis.ZP.rotationDegrees(-45));
            pose.mulPose(Axis.XP.rotationDegrees(-90));
            pose.mulPose(Axis.ZP.rotationDegrees(30));
            if (context == ItemDisplayContext.GUI || context == ItemDisplayContext.FIXED) {
                float s = FILL / l;
                pose.scale(s, s, s);
            }
            pose.translate(0, 0, -l / 2);
        }
    }

    private static void sparkTick(net.minecraft.client.multiplayer.ClientLevel level) {
        Set<ClientRounds.Round> now = Collections.newSetFromMap(new IdentityHashMap<>());
        for (ClientRounds.Round r : ClientRounds.live()) {
            ProjectileLook look = Ammo.lookOrNull(r.preset().id());
            if (look == null || !look.sparks() || r.ended()) {
                continue;
            }
            now.add(r);
            if (sparks == null || sparks.isExpired()) {
                sparks = new MagnesiumSparks(level, r.position());
                FlywheelEffectManager.spawn(sparks);
            }
            if (!r.resting()) {
                sparks.lay(r.previous(), r.position(), r.velocity(), level.random);
            }
            SPARKED.put(r, new Vec3[]{r.position(), r.velocity()});
        }
        SPARKED.entrySet().removeIf(e -> {
            if (now.contains(e.getKey())) {
                return false;
            }
            sparks.burst(e.getValue()[0], e.getValue()[1], level.random);
            return true;
        });
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        var level = Minecraft.getInstance().level;
        if (level == null || !FlywheelEffectManager.isAvailable(level)) {
            TRAILED.clear();
            SPARKED.clear();
            return;
        }
        if (AmmoModels.anySparks()) {
            sparkTick(level);
        }
        if (!AmmoModels.anyTrail()) {
            TRAILED.clear();
            return;
        }
        Set<ClientRounds.Round> now = Collections.newSetFromMap(new IdentityHashMap<>());
        now.addAll(ClientRounds.live());
        liveNow = now;
        for (ClientRounds.Round r : now) {
            ProjectileLook look = Ammo.lookOrNull(r.preset().id());
            if (look == null || !look.visible() || !look.trail() || !TRAILED.add(r)) {
                continue;
            }
            FlywheelEffectManager.spawn(new InstancedTrailEffect(level, new InstancedTrailEffect.Source() {
                @Override
                public boolean gone() {
                    return r.ended() || !liveNow.contains(r);
                }

                @Override
                public Vec3 emitPoint() {
                    return r.previous();
                }

                @Override
                public boolean laying() {
                    return !r.resting();
                }
            }));
        }
        TRAILED.retainAll(now);
    }
}
