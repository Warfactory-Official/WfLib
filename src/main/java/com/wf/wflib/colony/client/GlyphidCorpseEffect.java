package com.wf.wflib.colony.client;

import com.wf.wflib.fx.api.FlywheelEffectManager;
import com.wf.wflib.fx.api.WFFlywheelEffect;
import dev.engine_room.flywheel.api.visual.EffectVisual;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.LevelAccessor;
import org.jetbrains.annotations.Nullable;

/** One effect for every glyphid corpse; ticks the sims. */
final class GlyphidCorpseEffect implements WFFlywheelEffect {

    private static @Nullable GlyphidCorpseEffect live;

    private final ClientLevel level;
    private boolean expired;

    private GlyphidCorpseEffect(ClientLevel level) {
        this.level = level;
    }

    static void ensureLive(ClientLevel level) {
        GlyphidCorpseEffect current = live;
        if (current != null && !current.expired && current.level == level) {
            return;
        }
        GlyphidCorpseEffect effect = new GlyphidCorpseEffect(level);
        live = effect;
        FlywheelEffectManager.spawn(effect);
    }

    @Override
    public LevelAccessor level() {
        return level;
    }

    @Override
    public EffectVisual<?> visualize(VisualizationContext ctx, float partialTick) {
        return new GlyphidCorpseVisual(ctx, this, partialTick);
    }

    @Override
    public void tickEffect() {
        GlyphidCorpses.tick(level);
        expired = GlyphidCorpses.isEmpty();
    }

    @Override
    public boolean isExpired() {
        return expired;
    }
}
