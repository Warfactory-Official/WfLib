package com.wf.wflib.artifact.api;

import com.wf.wflib.damage.api.WFDamageTypes;
import com.wf.wflib.round.api.RoundDamageSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import org.jetbrains.annotations.Nullable;


/** STALKER artefacts as items: dropped ones roll as {@link ZoneArtifact}; GAMMA's hit kinds ({@link #hit}). Worn: {@link Modules}. */
public final class Artifacts {
    private Artifacts() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, Artifacts::onJoin);
    }

    /** Fresh drops swap inline; {@link ArtifactItem#createEntity}'s swap lands a task later (kept for disk loads). */
    private static void onJoin(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() || !(event.getLevel() instanceof ServerLevel level)
                || event.getEntity().getClass() != ItemEntity.class) {
            return;
        }
        ItemEntity item = (ItemEntity) event.getEntity();
        if (item.getItem().getItem() instanceof ArtifactItem) {
            event.setCanceled(true);
            level.addFreshEntity(ZoneArtifact.dropped(level, item, item.getItem()));
        }
    }

    /** STALKER's hit kind for a damage: what an artefact's {@code *_immunity} answers to. */
    @Nullable
    public static Artifact.Hit hit(DamageSource source) {
        if (source.is(WFDamageTypes.ELECTRIC) || source.is(DamageTypes.LIGHTNING_BOLT)) {
            return Artifact.Hit.SHOCK;
        }
        if (source.is(DamageTypeTags.IS_FIRE) || source.is(WFDamageTypes.FIRE)) {
            return Artifact.Hit.BURN;
        }
        if (source.is(DamageTypeTags.IS_EXPLOSION) || source.is(WFDamageTypes.EXPLOSIVE)) {
            return Artifact.Hit.EXPLOSION;
        }
        if (source.is(WFDamageTypes.PSY)) {
            return Artifact.Hit.PSY;
        }
        if (source.is(WFDamageTypes.ACID) || source.is(WFDamageTypes.GAS)) {
            return Artifact.Hit.CHEMICAL;
        }
        if (source instanceof RoundDamageSource || source.is(DamageTypeTags.IS_PROJECTILE)) {
            return Artifact.Hit.BULLET;
        }
        if (source.is(WFDamageTypes.GRAVITY_ANOMALY) || source.is(DamageTypeTags.IS_FALL)
                || source.is(DamageTypes.FLY_INTO_WALL) || source.is(DamageTypes.FALLING_BLOCK)
                || source.is(DamageTypes.FALLING_ANVIL)) {
            return Artifact.Hit.STRIKE;
        }
        if (source.is(DamageTypes.MOB_ATTACK) || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO)
                || source.is(DamageTypes.PLAYER_ATTACK)) {
            return Artifact.Hit.WOUND;
        }
        return null;
    }

}
