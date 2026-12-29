package com.wf.wflib.world.live;

import com.wf.wflib.world.api.PlanetShape;
import com.wf.wflib.world.api.PlanetShapes;
import com.wf.wflib.world.WorldSystem;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wf.wflib.world.alloc.ResourceCommands;
import com.wf.wflib.world.api.ResourceGenerators;
import com.wf.wflib.world.road.WorldgenPackProvider;
import com.wf.wflib.world.gen.WfConfig;
import com.wf.wflib.world.gen.WfPack;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.world.level.dimension.LevelStem;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import com.wf.wflib.platform.ids.Ids;

/**
 * What an edit session layers the generated pack onto: base registries, the selected packs minus any wfworld-generated
 * one (bottom..top), reference data for overrides, starting config.
 */
public final class WfBase implements AutoCloseable {

    /** Directory (and {@code file/} pack id suffix) the editor writes the pack to. */
    public static final String PACK_DIR = "wfworld";
    public static final Set<String> GENERATED = Set.of(WorldgenPackProvider.PACK_ID, "file/" + PACK_DIR);

    public final String label;
    public final RegistryAccess.Frozen context;
    final List<PackResources> packs;
    private final List<PackResources> owned;
    public final LevelStem stem;
    /** Config of the topmost generated pack; else defaults, with {@link #defaultResources} for a new world. */
    public final WfConfig initial;
    /** Where {@link #initial} came from. */
    public final String initialSource;
    /** Resource catalog: canonical system -> entries {id, weight, dimensions}. */
    public final JsonObject catalog;
    public final Map<String, Set<String>> catalogIds = new TreeMap<>();
    /** New world only, see {@link DefaultResources}. */
    @Nullable
    private final JsonObject defaultResources;
    final com.wf.wflib.world.gen.Overrides.RefData ref;
    private final PackResources vanilla;
    private final PackResources lithosphere;

    /** Null: flat. The world type decides; a config of the other kind is not taken over. */
    @Nullable
    public final PlanetShape planet;

    /** all: selected packs bottom..top; owned => closed with this. */
    public WfBase(String label, RegistryAccess.Frozen context, List<PackResources> all, boolean owned,
            LevelStem stem, @Nullable MinecraftServer server) {
        this.label = label;
        this.context = context;
        this.stem = stem;
        this.owned = owned ? all : List.of();
        this.planet = PlanetShapes.of(stem.generator());
        List<PackResources> base = new ArrayList<>();
        WfConfig found = null;
        String from = "defaults";
        for (int i = all.size() - 1; i >= 0; i--) {
            PackResources p = all.get(i);
            if (!GENERATED.contains(p.packId())) {
                continue;
            }
            if (found == null) {
                found = readConfig(p);
                if (found != null && found.isPlanet() != (planet != null)) {
                    found = null;
                }
                if (found != null) {
                    if (planet != null) {
                        found.planetFace = planet.faceSize();
                    }
                    from = p.packId();
                }
            }
        }
        for (PackResources p : all) {
            if (!GENERATED.contains(p.packId())) {
                base.add(p);
            }
        }
        this.packs = List.copyOf(base);
        this.initialSource = from;
        this.vanilla = base.stream().filter(p -> p.packId().equals("vanilla")).findFirst()
                .orElseThrow(() -> new IllegalStateException("vanilla data pack not selected"));
        ResourceLocation probe = Ids.of("lithosphere",
                "worldgen/density_function/sloped_cheese.json");
        this.lithosphere = base.stream().filter(p -> p.getResource(PackType.SERVER_DATA, probe) != null).findFirst()
                .orElseThrow(() -> new IllegalStateException("lithosphere data not in any selected pack"));
        this.ref = new com.wf.wflib.world.gen.Overrides.RefData() {
            @Override
            public JsonElement read(String layer, String path) {
                return WfBase.read(pack(layer), path);
            }

            @Override
            public List<String> list(String layer, String dir) {
                String[] parts = dir.split("/", 3);
                List<String> out = new ArrayList<>();
                pack(layer).listResources(PackType.SERVER_DATA, parts[1], parts[2], (id, s) -> {
                    String rest = id.getPath().substring(parts[2].length() + 1);
                    if (!rest.contains("/")) {
                        out.add(rest);
                    }
                });
                out.sort(null);
                return out;
            }
        };
        this.catalog = ResourceCommands.catalog(context, server);
        for (var e : catalog.entrySet()) {
            Set<String> ids = new HashSet<>();
            for (JsonElement x : e.getValue().getAsJsonArray()) {
                ids.add(x.getAsJsonObject().get("id").getAsString());
            }
            catalogIds.put(e.getKey(), ids);
        }
        this.defaultResources = server != null ? null
                : DefaultResources.of(ResourceGenerators.REGISTRY.values(), catalog, catalogIds);
        this.initial = found != null ? found : withDefaultResources(defaults());
    }

    /** False for a generated pack of the other kind of world: a flat map on a planet or the other way round. */
    public static boolean fits(PackResources pack, LevelStem stem) {
        WfConfig c = GENERATED.contains(pack.packId()) ? readConfig(pack) : null;
        return c == null || c.isPlanet() == (PlanetShapes.of(stem.generator()) != null);
    }

    public WfConfig defaults() {
        if (planet == null) {
            return WfConfig.defaults();
        }
        WfConfig c = WfConfig.planetDefaults();
        c.planetFace = planet.faceSize();
        return c;
    }

    /** {@code c} (a preset or the defaults) with the new-world resource rules; unchanged when there are none. */
    public WfConfig withDefaultResources(WfConfig c) {
        if (defaultResources != null) {
            DefaultResources.apply(c, defaultResources);
        }
        return c;
    }

    /** Integrated server: its selected packs and full registries (what-if editing; the world is unchanged). */
    public static WfBase server(MinecraftServer server) {
        RegistryAccess.Frozen access = server.registryAccess();
        LevelStem stem = access.registryOrThrow(Registries.LEVEL_STEM).getOrThrow(LevelStem.OVERWORLD);
        return new WfBase("this world (what-if)", access, server.getResourceManager().listPacks().toList(), false,
                stem, server);
    }

    private PackResources pack(String layer) {
        return switch (layer) {
            case "vanilla" -> vanilla;
            case "lithosphere" -> lithosphere;
            default -> throw new IllegalArgumentException("reference layer " + layer);
        };
    }

    static JsonElement read(PackResources p, String path) {
        String[] parts = path.split("/", 3);
        IoSupplier<InputStream> s = p.getResource(PackType.SERVER_DATA,
                Ids.of(parts[1], parts[2]));
        if (s == null) {
            throw new IllegalStateException(p.packId() + " has no " + path);
        }
        try (InputStream in = s.get()) {
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** {@link #initial} at a level seed; without a generated pack its layout and roads follow the seed too. */
    public WfConfig initialAt(long seed) {
        if (initialSource.equals("defaults")) {
            return initial.reseed(seed);
        }
        initial.worldSeed = seed;
        return initial;
    }

    /** wfworld.json (written by this editor) or layout.json's config (wfworld build). */
    @Nullable
    private static WfConfig readConfig(PackResources p) {
        for (String file : List.of(WfPack.CONFIG_FILE, "layout.json")) {
            IoSupplier<InputStream> s = p.getRootResource(file);
            if (s == null) {
                continue;
            }
            try (InputStream in = s.get()) {
                JsonElement e = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
                if (file.equals("layout.json")) {
                    e = e.getAsJsonObject().get("config");
                }
                return WfConfig.parse(e.toString());
            } catch (IOException | RuntimeException e) {
                WorldSystem.LOGGER.warn("wfworld config in {} unreadable: {}", p.packId(), e.toString());
            }
        }
        return null;
    }

    /** -9 when unknown, as Go Base.FirstOctave. */
    public int firstOctave(String id) {
        return context.registryOrThrow(Registries.NOISE).getOptional(Ids.parse(id))
                .map(n -> n.firstOctave()).orElse(-9);
    }

    public List<JsonObject> catalogEntries(String system) {
        List<JsonObject> out = new ArrayList<>();
        JsonArray a = catalog.getAsJsonArray(system);
        if (a != null) {
            a.forEach(e -> out.add(e.getAsJsonObject()));
        }
        return out;
    }

    public ResourceKey<net.minecraft.world.level.Level> dimension() {
        return Registries.levelStemToLevel(LevelStem.OVERWORLD);
    }

    @Override
    public void close() {
        owned.forEach(PackResources::close);
    }
}
