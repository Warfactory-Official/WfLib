package com.wf.wflib.mixin.world;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.wf.wflib.world.spawn.SpawnSpots;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MinecraftServer.class)
abstract class MixinMinecraftServerSpawnAreas {

    @ModifyExpressionValue(method = "setInitialSpawn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/biome/Climate$Sampler;findSpawnPosition()Lnet/minecraft/core/BlockPos;"))
    private static BlockPos wflib$firstArea(BlockPos vanilla, @Local(argsOnly = true) ServerLevel level) {
        BlockPos spot = SpawnSpots.INSTANCE.forWorld(level);
        return spot != null ? spot : vanilla;
    }
}
