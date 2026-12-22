package com.wf.wflib.mixin.world;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.wf.wflib.world.spawn.SpawnSpots;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Optional;

@Mixin(PlayerList.class)
abstract class MixinPlayerListSpawnAreas {

    @Shadow
    @Final
    private MinecraftServer server;

    @ModifyExpressionValue(method = "placeNewPlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;load(Lnet/minecraft/server/level/ServerPlayer;)Ljava/util/Optional;"))
    private Optional<CompoundTag> wflib$firstJoin(Optional<CompoundTag> saved,
            @Local(argsOnly = true) ServerPlayer player) {
        if (saved.isEmpty() && player.getClass() == ServerPlayer.class) {
            BlockPos spot = SpawnSpots.INSTANCE.forPlayer(server.overworld(), player.getUUID());
            if (spot != null) {
                player.setPos(Vec3.atBottomCenterOf(spot));
            }
        }
        return saved;
    }
}
