package com.wf.wflib.mixin.world;

import com.wf.wflib.platform.world.Levels;
import com.wf.wflib.world.api.PlanetShapes;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.progress.ChunkProgressListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** After lithostitched's wraps (before loadLevel on a client, initServer on a dedicated server), before noises are wired. */
@Mixin(MinecraftServer.class)
abstract class MixinMinecraftServerPlanet {

    @Inject(method = "createLevels", at = @At("HEAD"))
    private void wflib$planetFunctions(ChunkProgressListener listener, CallbackInfo ci) {
        PlanetShapes.refresh(Levels.overworldStem(((MinecraftServer) (Object) this).registryAccess()).generator());
    }
}
