package com.wf.wflib.mixin.world;

import com.wf.wflib.world.spawn.SpawnSpots;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayer.class)
abstract class MixinServerPlayerSpawnAreas {

    @Shadow
    public ServerGamePacketListenerImpl connection;

    /** No connection = constructor: every login and respawn, result discarded. */
    @Inject(method = "adjustSpawnLocation", at = @At("HEAD"), cancellable = true)
    private void wflib$spawnArea(ServerLevel level, BlockPos pos, CallbackInfoReturnable<BlockPos> cir) {
        if (connection != null) {
            BlockPos spot = SpawnSpots.INSTANCE.forPlayer(level, ((ServerPlayer) (Object) this).getUUID());
            if (spot != null) {
                cir.setReturnValue(spot);
            }
        }
    }
}
