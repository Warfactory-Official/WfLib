package com.wf.wflib.fire.foam;

import com.wf.wflib.compat.api.WarforgeCompat;
import com.wf.wflib.fire.FireSystem;
import com.wf.wflib.fire.api.FireLingeringEntity;
import com.wf.wflib.fire.api.FireType;
import com.wf.wflib.fire.api.FireTypes;
import com.wf.wflib.fire.api.WFFire;
import com.wf.wflib.fire.api.WFFireData;
import com.wf.wflib.fire.api.event.FireDouseEvent;
import com.wf.wflib.mist.api.WFFluids;
import com.wf.wflib.mist.api.spray.SprayContact;
import com.wf.wflib.mist.api.spray.SprayJet;
import com.wf.wflib.mist.api.spray.SprayPayload;
import com.wf.wflib.mist.api.spray.SprayPayloads;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.NeoForge;

/** Foam spray: puts out every fire, thermite included, and settles in layers. */
public final class Foam {
    private static final double PATCH_REACH = 1.5;
    private static final int MAX_LAYERS = 4;

    private Foam() {
    }

    public static void register() {
        SprayPayloads.register(WFFluids.FOAM.getId(), SprayPayload.INERT.color(0xFFF2F5F8).asDousing()
                .jet(new SprayJet(0.8F, 0.03F, 0.96F, 0.8F, 22, 0.25F, 0.02F, SprayJet.Surface.STOP, false, new Hit())));
    }

    static void smother(Entity entity) {
        entity.clearFire();
        if (entity instanceof LivingEntity living) {
            WFFireData data = WFFire.get(living);
            for (FireType type : FireTypes.all()) {
                if (data.isBurning(type)) {
                    data.setTicks(type, 0);
                }
            }
        }
    }

    private static final class Hit implements SprayJet.Hit {
        @Override
        public void entity(ServerLevel level, SprayContact at, Entity target) {
            if (target instanceof FireLingeringEntity patch) {
                patch.discard();
                return;
            }
            smother(target);
            if (!(target instanceof LivingEntity)) {
                NeoForge.EVENT_BUS.post(new FireDouseEvent(target, at.position(), true));
            }
        }

        @Override
        public void block(ServerLevel level, SprayContact at, BlockHitResult hit) {
            BlockPos centre = hit.getBlockPos();
            boolean fizz = false;
            for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-1, -1, -1), centre.offset(1, 1, 1))) {
                BlockState state = level.getBlockState(pos);
                if (state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE)) {
                    level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                    fizz = true;
                } else if (state.getBlock() instanceof CampfireBlock && state.getValue(CampfireBlock.LIT)) {
                    level.setBlockAndUpdate(pos, state.setValue(CampfireBlock.LIT, false));
                    fizz = true;
                }
            }
            for (FireLingeringEntity patch : level.getEntitiesOfClass(FireLingeringEntity.class,
                    new AABB(centre).inflate(PATCH_REACH))) {
                patch.discard();
                fizz = true;
            }
            if (fizz) {
                level.playSound(null, centre, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.6F,
                        1.5F + level.random.nextFloat() * 0.5F);
            }
            settle(level, at, centre, centre.relative(hit.getDirection()));
        }

        private static void settle(ServerLevel level, SprayContact at, BlockPos struck, BlockPos face) {
            BlockPos pos = level.getBlockState(struck).is(FireSystem.FOAM.get()) ? struck : face;
            BlockState state = level.getBlockState(pos);
            boolean foam = state.is(FireSystem.FOAM.get());
            BlockState next = foam ? state.setValue(FoamBlock.LAYERS, Math.min(MAX_LAYERS, state.getValue(FoamBlock.LAYERS) + 1))
                    : FireSystem.FOAM.get().defaultBlockState();
            if (next == state || !foam && !state.isAir() || !next.canSurvive(level, pos)
                    || WarforgeCompat.claimProtected(level, at.owner() == null ? null : at.owner().getUUID(), pos)) {
                return;
            }
            level.setBlockAndUpdate(pos, next);
        }
    }
}
