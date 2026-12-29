package com.wf.wflib.mixin.world.server;

import com.wf.wflib.platform.ids.Ids;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.world.live.DefaultPack;
import net.minecraft.server.Main;
import net.minecraft.server.WorldStem;
import net.minecraft.server.dedicated.DedicatedServerSettings;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Function;

@Mixin(Main.class)
public abstract class MixinServerMain {

    /** Generation needs loaded registries, the pack changes them => second load. Failure stops the start. */
    @WrapOperation(method = "main", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/Util;blockUntilDone(Ljava/util/function/Function;)Ljava/util/concurrent/CompletableFuture;"))
    private static CompletableFuture<WorldStem> wflib$generateDefaultPack(
            Function<Executor, CompletableFuture<WorldStem>> load, Operation<CompletableFuture<WorldStem>> original,
            @Local PackRepository packs, @Local DedicatedServerSettings settings,
            @Local LevelStorageSource.LevelStorageAccess storage) {
        CompletableFuture<WorldStem> first = original.call(load);
        if (!WFSystems.enabled("world") || storage.hasWorldData() || first.isCompletedExceptionally()
                || !Ids.of(DefaultPack.WARFACTORY).toString().equals(settings.getProperties().properties.getProperty("level-type"))) {
            return first;
        }
        WorldStem stem = first.join();
        if (!DefaultPack.generate(stem, packs, storage.getLevelPath(LevelResource.DATAPACK_DIR))) {
            return first;
        }
        stem.close();
        return original.call(load);
    }
}
