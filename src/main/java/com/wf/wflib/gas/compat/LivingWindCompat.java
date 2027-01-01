package com.wf.wflib.gas.compat;

import com.wf.wflib.platform.world.Levels;
import com.mojang.logging.LogUtils;
import com.wf.wflib.gas.api.VolatileApi;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.MethodHandles.Lookup;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

public final class LivingWindCompat {
   private static final String MOD = "livingwind";
   private static final double BLOCKS_PER_SECOND = 2.0;

   private LivingWindCompat() {
   }

   public static void init() {
      if (ModList.get().isLoaded("livingwind") && VolatileApi.wind() == null) {
         try {
            Class<?> snapshot = Class.forName("com.macatmovie.livingwind.wind.WindSnapshot");
            Lookup lookup = MethodHandles.publicLookup();
            MethodHandle at = lookup.findStatic(
                  Class.forName("com.macatmovie.livingwind.api.WindApi"), "getAt", MethodType.methodType(snapshot, ServerLevel.class, BlockPos.class)
               )
               .asType(MethodType.methodType(Object.class, ServerLevel.class, BlockPos.class));
            MethodType number = MethodType.methodType(float.class, Object.class);
            MethodHandle x = lookup.findVirtual(snapshot, "windX", MethodType.methodType(float.class)).asType(number);
            MethodHandle z = lookup.findVirtual(snapshot, "windZ", MethodType.methodType(float.class)).asType(number);
            VolatileApi.useWind((level, pos) -> read(at, x, z, level, pos));
            LogUtils.getLogger().info("Wind from Living Wind carries gas outdoors");
         } catch (ReflectiveOperationException | LinkageError e) {
            LogUtils.getLogger().warn("This version of Living Wind has no wind API that Volatile knows: its wind will not carry gas", e);
         }
      }
   }

   private static Vec3 read(MethodHandle at, MethodHandle x, MethodHandle z, ServerLevel level, BlockPos pos) {
      try {
         Object wind = (Object)at.invokeExact((ServerLevel)level, (BlockPos)pos);
         return Levels.vec((float)x.invokeExact((Object)wind) * 2.0, 0.0, (float)z.invokeExact((Object)wind) * 2.0);
      } catch (Throwable e) {
         LogUtils.getLogger().warn("Living Wind failed: its wind will not carry gas until the game restarts", e);
         VolatileApi.useWind(null);
         return Vec3.ZERO;
      }
   }
}
