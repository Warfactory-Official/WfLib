package com.wf.wflib.fx.api;

import net.neoforged.neoforge.client.model.data.ModelData;
import com.wf.gemrender.particle.ParticleModels;
import com.wf.gemrender.particle.ParticleQuad;
import dev.engine_room.flywheel.api.model.Model;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Sprite-keyed cache, plain map not {@link FlywheelModels}'s {@code RendererReloadCache}: no reload hook => entries leak across resource reloads. */
public final class BlockChipModels {

    private static final Map<TextureAtlasSprite, Model> CHIPS = new ConcurrentHashMap<>();

    private BlockChipModels() {
    }

    public static final int QUARTERS = 4;

    private static final Map<TextureAtlasSprite, Model[]> QUARTER_CHIPS = new ConcurrentHashMap<>();

    /** A quarter-by-quarter texel window of the particle sprite, {@code quarter} in [0, {@link #QUARTERS}). */
    public static Model quarter(BlockState state, int quarter) {
        TextureAtlasSprite sprite = sprite(state);
        Model[] models = QUARTER_CHIPS.computeIfAbsent(sprite, s -> new Model[QUARTERS]);
        if (models[quarter] == null) {
            float width = (sprite.getU1() - sprite.getU0()) / 4F;
            float height = (sprite.getV1() - sprite.getV0()) / 4F;
            float u = sprite.getU0() + width * (quarter % 2 * 2 + quarter / 2);
            float v = sprite.getV0() + height * (quarter / 2 * 2 + quarter % 2);
            models[quarter] = ParticleModels.sprite(ParticleQuad.ofUv(u, v, u + width, v + height),
                    InventoryMenu.BLOCK_ATLAS);
        }
        return models[quarter];
    }

    private static TextureAtlasSprite sprite(BlockState state) {
        return Minecraft.getInstance()
                .getBlockRenderer()
                .getBlockModel(state)
                .getParticleIcon(ModelData.EMPTY);
    }

    public static Model of(BlockState state) {
        TextureAtlasSprite sprite = sprite(state);

        return CHIPS.computeIfAbsent(sprite, s -> ParticleModels.sprite(
                ParticleQuad.ofUv(s.getU0(), s.getV0(), s.getU1(), s.getV1()),
                InventoryMenu.BLOCK_ATLAS));
    }
}
