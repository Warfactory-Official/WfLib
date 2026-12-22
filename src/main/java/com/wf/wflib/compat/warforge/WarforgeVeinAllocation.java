package com.wf.wflib.compat.warforge;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import com.flansmod.warforge.api.WarforgeAPI;
import com.flansmod.warforge.api.vein.VeinSample;
import com.flansmod.warforge.api.vein.VeinView;
import com.flansmod.warforge.api.vein.VeinWeightProvider;

import com.wf.wflib.world.api.AllocationIndex;
import com.wf.wflib.world.api.AllocationIndexManager;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;

/** {@link WarforgeVeinSystem} rules -> WarForge's vein roll; WarForge loaded only. */
public final class WarforgeVeinAllocation {

    private WarforgeVeinAllocation() {}

    public static void install() {
        WarforgeAPI.setVeinWeightProvider(new VeinWeightProvider() {

            @Override
            public ToDoubleFunction<VeinView> multipliers(ResourceKey<Level> dim, int chunkX, int chunkZ) {
                return WarforgeVeinAllocation.multipliers(dim, chunkX, chunkZ);
            }

            @Override
            public Assignment assigned(ResourceKey<Level> dim, int chunkX, int chunkZ) {
                AllocationIndex index = index(dim);
                List<AllocationIndex.Pick> picks = index == null ? null
                        : index.picks(WarforgeVeinSystem.INSTANCE, chunkX, chunkZ);
                if (picks == null) {
                    return null;
                }
                AllocationIndex.Pick pick = picks.getFirst();
                return new Assignment(pick.target().isEmpty() ? null : WarforgeAPI.findVein(pick.target()),
                        pick.richness());
            }

            @Override
            public double richness(ResourceKey<Level> dim, int chunkX, int chunkZ, VeinView vein) {
                AllocationIndex index = index(dim);
                return index == null ? 1.0 : index.richness(WarforgeVeinSystem.INSTANCE, vein.key(),
                        (chunkX << 4) + 8.0, (chunkZ << 4) + 8.0);
            }
        });
    }

    @Nullable
    private static AllocationIndex index(ResourceKey<Level> dim) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        ServerLevel level = server == null ? null : server.getLevel(dim);
        return level == null ? null : AllocationIndexManager.get(level);
    }

    public static boolean knows(String translationKey) {
        VeinView vein = WarforgeAPI.findVein(translationKey);
        return vein != null && vein.key().equals(translationKey);
    }

    public static String rolled(ServerLevel level, int chunkX, int chunkZ) {
        if (WarforgeAPI.veins().isEmpty()) {
            return "unloaded";
        }
        VeinSample sample = WarforgeAPI.veinAt(level, chunkX, chunkZ);
        return sample == null ? "none" : sample.vein().key() + " " + sample.quality();
    }

    /**
     * No server (Create World): the file WarForge will load ({@code VeinConfigHandler}), same shape as {@link #catalog()};
     * null when absent (WarForge writes its default stub on first start => targets unchecked).
     */
    @Nullable
    public static JsonArray catalogFromConfig() {
        java.nio.file.Path file = net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve("warforge").resolve("veins.toml");
        if (!java.nio.file.Files.isRegularFile(file)) {
            return null;
        }
        com.electronwill.nightconfig.core.CommentedConfig toml;
        try (var reader = java.nio.file.Files.newBufferedReader(file)) {
            toml = new com.electronwill.nightconfig.toml.TomlParser().parse(reader);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        List<com.electronwill.nightconfig.core.Config> veins = toml.getOrElse("veins", List.of());
        JsonArray out = new JsonArray();
        veins.stream().sorted(Comparator.comparing(v -> v.<String>get("key"))).forEach(v -> {
            JsonObject o = new JsonObject();
            o.addProperty("id", v.<String>get("key"));
            JsonObject dims = new JsonObject();
            for (com.electronwill.nightconfig.core.Config d : v.<List<com.electronwill.nightconfig.core.Config>>getOrElse(
                    "dims", List.of())) {
                dims.addProperty(d.get("id"), ((Number) d.get("weight")).doubleValue());
            }
            o.add("dimensions", dims);
            out.add(o);
        });
        return out;
    }

    /** {@code [{id: translation key, dimensions: {dim: weight 0..1}}]}; server thread only. */
    public static JsonArray catalog() {
        JsonArray out = new JsonArray();
        WarforgeAPI.veins().stream()
                .sorted(Comparator.comparing(VeinView::key))
                .forEach(vein -> {
                    JsonObject o = new JsonObject();
                    o.addProperty("id", vein.key());
                    JsonObject dims = new JsonObject();
                    vein.dimWeights().entrySet().stream()
                            .sorted(Comparator.comparing(e -> e.getKey().location().toString()))
                            .forEach(e -> dims.addProperty(e.getKey().location().toString(), e.getValue()));
                    o.add("dimensions", dims);
                    out.add(o);
                });
        return out;
    }

    @Nullable
    private static ToDoubleFunction<VeinView> multipliers(ResourceKey<Level> dim, int chunkX, int chunkZ) {
        AllocationIndex index = index(dim);
        if (index == null || index.weightRules(WarforgeVeinSystem.INSTANCE).isEmpty()) {
            return null;
        }
        double x = (chunkX << 4) + 8.0;
        double z = (chunkZ << 4) + 8.0;
        Map<String, Double> local = new HashMap<>();
        boolean stock = true;
        for (VeinView vein : WarforgeAPI.veins()) {
            double m = index.multiplier(WarforgeVeinSystem.INSTANCE, vein.key(), x, z);
            // richness only reaches the quality through the weighted roll
            stock &= m == 1.0 && index.richness(WarforgeVeinSystem.INSTANCE, vein.key(), x, z) == 1.0;
            local.put(vein.key(), m);
        }
        return stock ? null : vein -> local.getOrDefault(vein.key(), 1.0);
    }
}
