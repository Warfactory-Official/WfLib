package com.wf.wflib.world.preview;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;

import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Map;

/**
 * Lithostitched server-start wraps for a world that has no server yet (Create World): {@code wrap_density_function}
 * mutates registry holders (undone by {@link #restore}), {@code wrap_noise_router} -> settings copy. Reflection:
 * 1.7.13 and 1.8 share these names, no compile dependency.
 */
public final class LithostitchedCompat {

    private static final String PKG = "dev.worldgen.lithostitched.";

    private final Deque<Runnable> undo = new ArrayDeque<>();

    /** Applies function wraps in priority order, like {@code ModifierManager.applyModifiers}. */
    public void wrapFunctions(RegistryAccess registries) throws ReflectiveOperationException {
        Class<?> type = Class.forName(PKG + "worldgen.modifier.WrapDensityFunctionModifier");
        List<Object> mods = new ArrayList<>(modifiers(registries, type));
        Method priority = type.getMethod("priority");
        Method target = type.getMethod("targetFunction");
        Method apply = type.getMethod("apply", RegistryAccess.class);
        mods.sort(Comparator.comparingInt(m -> {
            try {
                return (Integer) priority.invoke(m);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }));
        Method bind = Holder.Reference.class.getDeclaredMethod("bindValue", Object.class);
        bind.setAccessible(true);
        for (Object m : mods) {
            if (target.invoke(m) instanceof Holder.Reference<?> ref) {
                Object before = ref.value();
                undo.push(() -> {
                    try {
                        bind.invoke(ref, before);
                    } catch (ReflectiveOperationException e) {
                        throw new IllegalStateException(e);
                    }
                });
            }
            apply.invoke(m, registries);
        }
    }

    public NoiseGeneratorSettings wrapRouter(RegistryAccess registries, ResourceKey<Level> dimension,
            NoiseGeneratorSettings s) throws ReflectiveOperationException {
        Class<?> type = Class.forName(PKG + "worldgen.modifier.WrapNoiseRouterModifier");
        Method dim = type.getMethod("dimension");
        List<Object> mods = new ArrayList<>();
        for (Object m : modifiers(registries, type)) {
            if (dimension.equals(dim.invoke(m))) {
                mods.add(m);
            }
        }
        if (mods.isEmpty()) {
            return s;
        }
        Class<?> targetType = Class.forName(PKG + "api.worldgen.util.NoiseRouterTarget");
        Object[] targets = targetType.getEnumConstants();
        Method modify = type.getMethod("modifyDensityFunction", targetType, DensityFunction.class, List.class);
        NoiseRouter r = s.noiseRouter();
        DensityFunction[] parts = { r.barrierNoise(), r.fluidLevelFloodednessNoise(), r.fluidLevelSpreadNoise(),
                r.lavaNoise(), r.temperature(), r.vegetation(), r.continents(), r.erosion(), r.depth(), r.ridges(),
                r.initialDensityWithoutJaggedness(), r.finalDensity(), r.veinToggle(), r.veinRidged(), r.veinGap() };
        if (targets.length != parts.length) {
            throw new IllegalStateException("NoiseRouterTarget has " + targets.length + " values");
        }
        for (int i = 0; i < parts.length; i++) {
            parts[i] = (DensityFunction) modify.invoke(null, targets[i], parts[i], mods);
        }
        NoiseRouter router = new NoiseRouter(parts[0], parts[1], parts[2], parts[3], parts[4], parts[5], parts[6],
                parts[7], parts[8], parts[9], parts[10], parts[11], parts[12], parts[13], parts[14]);
        return new NoiseGeneratorSettings(s.noiseSettings(), s.defaultBlock(), s.defaultFluid(), router,
                s.surfaceRule(), s.spawnTarget(), s.seaLevel(), s.disableMobGeneration(), s.aquifersEnabled(),
                s.oreVeinsEnabled(), s.useLegacyRandomSource());
    }

    /**
     * {@code BiomeInjectorManager.applyBiomeInjectors} for one stem: injectors + regions of {@code dimension} from
     * {@code registries} wrap {@code source} in an {@code InjectorBiomeSource}; none => {@code source}.
     */
    public static net.minecraft.world.level.biome.BiomeSource injectBiomes(RegistryAccess registries,
            ResourceKey<net.minecraft.world.level.dimension.LevelStem> dimension, NoiseGeneratorSettings settings,
            net.minecraft.world.level.levelgen.RandomState randomState, long seed,
            net.minecraft.world.level.biome.BiomeSource source) throws ReflectiveOperationException {
        // Live server stem already injected from the world's packs => rebuild from the uninjected delegate.
        Class<?> injectorType = Class.forName(PKG + "impl.worldgen.biomeinjector.internal.InjectorBiomeSource");
        while (injectorType.isInstance(source)) {
            source = (net.minecraft.world.level.biome.BiomeSource) injectorType.getMethod("directDelegate").invoke(source);
        }
        Map<net.minecraft.resources.ResourceLocation, Object> injectors = new java.util.HashMap<>();
        registries.registry(ResourceKey.createRegistryKey(net.minecraft.resources.ResourceLocation
                .fromNamespaceAndPath("lithostitched", "biome_injector"))).ifPresent(r -> r.entrySet().forEach(e -> {
                    if (dimensionOf(e.getValue()).equals(dimension)) {
                        injectors.put(e.getKey().location(), e.getValue());
                    }
                }));
        if (injectors.isEmpty()) {
            return source;
        }
        Map<ResourceKey<?>, Object> regions = new java.util.HashMap<>();
        registries.registry(ResourceKey.createRegistryKey(net.minecraft.resources.ResourceLocation
                .fromNamespaceAndPath("lithostitched", "region"))).ifPresent(r -> r.entrySet().forEach(e -> {
                    if (dimensionOf(e.getValue()).equals(dimension)) {
                        regions.put(e.getKey(), e.getValue());
                    }
                }));
        net.minecraft.resources.ResourceLocation dim = dimension.location();
        var regionId = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                dim.getNamespace().equals("minecraft") ? "lithostitched" : dim.getNamespace(), "region/" + dim.getPath());
        java.util.Optional<net.minecraft.world.level.levelgen.DensityFunction> regionFunction = registries
                .registryOrThrow(net.minecraft.core.registries.Registries.DENSITY_FUNCTION).getOptional(regionId);
        Class<?> accessor = Class.forName(PKG + "mixin.common.RandomStateAccessor");
        Object random = accessor.getMethod("getRandom").invoke(randomState);
        Class<?> wrapperType = Class.forName(PKG + "api.worldgen.util.DensityFunctionWrapper");
        Object helper = wrapperType.getConstructor(long.class, boolean.class,
                net.minecraft.world.level.levelgen.RandomState.class,
                net.minecraft.world.level.levelgen.PositionalRandomFactory.class)
                .newInstance(seed, settings.useLegacyRandomSource(), randomState, random);
        Object injected = injectorType.getConstructor(net.minecraft.world.level.biome.BiomeSource.class)
                .newInstance(source);
        injectorType.getMethod("applyInjectors", Map.class, java.util.Optional.class, Map.class, wrapperType)
                .invoke(injected, injectors, regionFunction, regions, helper);
        return (net.minecraft.world.level.biome.BiomeSource) injected;
    }

    private static Object dimensionOf(Object injectorOrRegion) {
        try {
            return injectorOrRegion.getClass().getMethod("dimension").invoke(injectorOrRegion);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("lithostitched dimension(): " + e, e);
        }
    }

    public void restore() {
        while (!undo.isEmpty()) {
            undo.pop().run();
        }
    }

    private static List<Object> modifiers(RegistryAccess registries, Class<?> type)
            throws ReflectiveOperationException {
        Class<?> manager = Class.forName(PKG + "impl.worldgen.modifier.ModifierManager");
        MapCodec<?> codec = (MapCodec<?>) type.getField("CODEC").get(null);
        List<?> entries = (List<?>) manager.getMethod("getModifiersOfType", RegistryAccess.class, MapCodec.class)
                .invoke(null, registries, codec);
        List<Object> out = new ArrayList<>();
        for (Object e : entries) {
            out.add(((Map.Entry<?, ?>) e).getValue());
        }
        return out;
    }
}
