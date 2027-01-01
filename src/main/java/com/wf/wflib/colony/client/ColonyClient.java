package com.wf.wflib.colony.client;

import com.wf.wflib.colony.api.ColonyContent;
import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.GlyphidPackSyncPacket;
import com.wf.wflib.colony.api.GlyphidCastes;
import com.wf.wflib.colony.api.GlyphidEggs;
import com.wf.wflib.platform.gfx.Tints;
import com.wf.wflib.colony.GlyphidClutchBlock;
import com.wf.wflib.colony.GlyphidClutchBlockEntity;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import dev.engine_room.flywheel.api.visual.EntityVisual;
import dev.engine_room.flywheel.api.visualization.EntityVisualizer;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.api.visualization.VisualizerRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.world.entity.EntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Client wiring of {@code ColonySystem}; the entry class stays loadable on a bare server. */
public final class ColonyClient {
    private ColonyClient() {
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(EntityRenderersEvent.RegisterRenderers.class, event -> {
            event.registerEntityRenderer(ColonyContent.GLYPHID.get(), NoopRenderer::new);
            event.registerEntityRenderer(ColonyContent.GLYPHID_WAYPOINT.get(), NoopRenderer::new);
            event.registerEntityRenderer(ColonyContent.GLYPHID_BOMB.get(), NoopRenderer::new);
            // Benchmark targets are server-side furniture; nothing to draw.
            event.registerEntityRenderer(ColonyContent.DEBUG_DUMMY.get(), NoopRenderer::new);
        });
        modBus.addListener(RegisterColorHandlersEvent.Block.class, event -> Tints.block(event, ColonyContent.GLYPHID_CLUTCH.get(),
                GlyphidClutchBlockEntity.class, clutch -> GlyphidEggs.color(clutch.caste(), clutch.getBlockState().getValue(GlyphidClutchBlock.ROYAL))));
        modBus.addListener(RegisterColorHandlersEvent.Item.class, event -> event.register((stack, layer) ->
                0xFF000000 | GlyphidEggs.color(GlyphidEggs.caste(stack), GlyphidEggs.royal(stack)), ColonyContent.GLYPHID_EGG.get()));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> {
            GlyphidBlood.tick();
            GlyphidWingSounds.tick();
        });
        modBus.addListener(FMLClientSetupEvent.class, event -> event.enqueueWork(() -> {
            GlyphidModel.init();
            GlyphidBlood.init();
            bindGlyphid(ColonyContent.GLYPHID.get());
        }));
    }

    /** Server's glyphid pack, same parse. Integrated server: same JVM, table already its (with doctrines): kept. */
    public static void acceptPack(GlyphidPackSyncPacket pkt) {
        if (!Minecraft.getInstance().isLocalServer()) {
            GlyphidCastes.Table table = GlyphidCastes.parse(pkt.plans(), pkt.castes(), java.util.Map.of(), java.util.Map.of());
            GlyphidCastes.validate(table);
            GlyphidCastes.replace(table);
        }
        GlyphidModel.reskin();
    }

    private static <T extends EntityGlyphid> void bindGlyphid(EntityType<T> type) {
        VisualizerRegistry.setVisualizer(type, new EntityVisualizer<T>() {
            @Override
            public EntityVisual<? super T> createVisual(VisualizationContext ctx, T entity, float partialTick) {
                return new GlyphidVisual(ctx, entity);
            }

            /** F3+B: vanilla pass draws nothing (no-op renderer) but the hitbox, and the part boxes with it. */
            @Override
            public boolean skipVanillaRender(T entity) {
                return !Minecraft.getInstance().getEntityRenderDispatcher().shouldRenderHitBoxes();
            }
        });
    }
}
