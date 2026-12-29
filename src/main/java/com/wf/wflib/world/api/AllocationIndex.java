package com.wf.wflib.world.api;

import com.wf.wflib.world.WorldSystem;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import com.mojang.datafixers.util.Either;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import com.wf.wflib.world.alloc.SpacedDarts;
import com.wf.wflib.world.reveal.MapSnapshot;
import net.minecraft.world.level.levelgen.RandomSupport;
import com.wf.wflib.world.alloc.AllocationHash;
import com.wf.wflib.world.alloc.AnomalyCaveQuota;
import com.wf.wflib.world.alloc.ResourceAllocation;
import com.wf.wflib.world.alloc.Zone;
import com.wf.wflib.platform.ids.Ids;

/**
 * Every {@link ResourceAllocation} for one level, compiled: zones wired to this level's noise, targets checked.
 * Evaluation mirrored by {@code worldgen-workspace} allocation.go; change both.
 */
public final class AllocationIndex {

    public static final AllocationIndex EMPTY = new AllocationIndex(0L, Map.of(), Map.of(), Map.of(), Map.of(),
            Map.of(), new IdentityHashMap<>(), new IdentityHashMap<>(), Map.of(), List.of(), 0);

    @FunctionalInterface
    interface Field {

        double at(double x, double z);
    }

    /** Weight rules on one target: density and richness multiply across rules. */
    public static final class Target {

        private final List<Field> density = new ArrayList<>();
        private final List<Field> richness = new ArrayList<>();

        public double at(double x, double z) {
            double m = 1.0;
            for (Field field : density) {
                m *= field.at(x, z);
            }
            return m;
        }

        public double richness(double x, double z) {
            double r = 1.0;
            for (Field field : richness) {
                r *= field.at(x, z);
            }
            return r;
        }

        private Target with(Target other) {
            Target t = new Target();
            t.density.addAll(density);
            t.density.addAll(other.density);
            t.richness.addAll(richness);
            t.richness.addAll(other.richness);
            return t;
        }
    }

    /**
     * What a system cell holds before the stock roll; target "" => forced empty; rule -1 => painted.
     * {@code known} = chance a map site of this pick is known; < 0 => forms no site. {@code quota} >= 0 => cell of a
     * {@code count} rule, unique per index, its own site.
     */
    public record Pick(String target, double richness, boolean painted, int rule, double known, int quota) {}

    /** System cell of a chunk and the block point its fields are sampled at. */
    public record Cell(int x, int z, double sampleX, double sampleZ) {}

    private record AssignRule(int index, List<String> targets, double[] shares, Field density, Field richness,
            @Nullable Field select, double known, int count, double spacing, double bound,
            List<Field> continents) {

        String pick(long seed, AllocationSystem system, Cell cell) {
            double s = select != null ? select.at(cell.sampleX(), cell.sampleZ())
                    : AllocationHash.unit(AllocationHash.hash(seed, AllocationHash.salt("select/" + system.id()),
                            cell.x(), cell.z()));
            for (int k = 0; k < shares.length; k++) {
                if (s < shares[k]) {
                    return targets.get(k);
                }
            }
            return targets.getLast();
        }
    }

    private static final int TRIES_PER_PLACE = 20_000;

    private final long seed;
    private final Map<AllocationSystem, Map<String, Target>> weights;
    private final Map<AllocationSystem, Target> wildcard;
    private final Map<AllocationSystem, List<AssignRule>> assign;
    private final Map<AllocationSystem, Long2ObjectOpenHashMap<List<Pick>>> paint;
    private final Map<AllocationSystem, Long2ObjectOpenHashMap<List<Pick>>> quota = new HashMap<>();
    private final Map<AllocationSystem, Integer> grids;
    private final IdentityHashMap<PlacedFeature, Target> features;
    private final IdentityHashMap<PlacedFeature, String> featureIds;
    private final Map<AllocationExtension<?>, List<?>> extensions;
    private final List<AnomalyCaveQuota.Slot> caveSlots;
    private final Long2ObjectOpenHashMap<AnomalyCaveQuota.Slot> caveSlotAt = new Long2ObjectOpenHashMap<>();
    private final int sources;
    // diagnostics (dump / at): every file's zones by name, rules in file order as {density, richness}
    private Map<String, Field> zoneFields = Map.of();
    /** Null: flat world. Set before the index is shared. */
    @Nullable
    private PlanetShape planet;
    private List<Field[]> ruleFields = List.of();
    private List<ResourceAllocation.Rule> ruleSpecs = List.of();

    /** Cells whose sample point is no ground of a planet hold nothing. */
    private boolean offGround(Cell cell) {
        return planet != null && !planet.onFace((int) Math.floor(cell.sampleX()), (int) Math.floor(cell.sampleZ()));
    }

    private AllocationIndex(long seed, Map<AllocationSystem, Map<String, Target>> weights,
            Map<AllocationSystem, Target> wildcard, Map<AllocationSystem, List<AssignRule>> assign,
            Map<AllocationSystem, Long2ObjectOpenHashMap<List<Pick>>> paint,
            Map<AllocationSystem, Integer> grids, IdentityHashMap<PlacedFeature, Target> features,
            IdentityHashMap<PlacedFeature, String> featureIds, Map<AllocationExtension<?>, List<?>> extensions,
            List<AnomalyCaveQuota.Slot> caveSlots, int sources) {
        this.seed = seed;
        this.weights = weights;
        this.wildcard = wildcard;
        this.assign = assign;
        this.paint = paint;
        this.grids = grids;
        this.features = features;
        this.featureIds = featureIds;
        this.extensions = extensions;
        this.caveSlots = caveSlots;
        caveSlots.forEach(s -> caveSlotAt.put(ChunkPos.asLong(s.chunkX(), s.chunkZ()), s));
        this.sources = sources;
    }

    public boolean has(AllocationSystem system) {
        return weights.containsKey(system) || wildcard.containsKey(system) || assign.containsKey(system) ||
                paint.containsKey(system);
    }

    public boolean decides(AllocationSystem system) {
        return assign.containsKey(system) || paint.containsKey(system);
    }

    @Nullable
    public Target target(AllocationSystem system, String target) {
        Target t = weights.getOrDefault(system, Map.of()).get(target);
        return t != null ? t : wildcard.get(system);
    }

    /** Targets named by weight rules, for listings; {@code *} under its own key. */
    public Map<String, Target> weightRules(AllocationSystem system) {
        Map<String, Target> out = new HashMap<>(weights.getOrDefault(system, Map.of()));
        Target any = wildcard.get(system);
        if (any != null) {
            out.put("*", any);
        }
        return out;
    }

    public double multiplier(AllocationSystem system, String target, double x, double z) {
        Target t = target(system, target);
        return t == null ? 1.0 : t.at(x, z);
    }

    public double richness(AllocationSystem system, String target, double x, double z) {
        Target t = target(system, target);
        return t == null ? 1.0 : t.richness(x, z);
    }

    @Nullable
    public Target feature(PlacedFeature feature) {
        return features.isEmpty() ? null : features.get(feature);
    }

    /** Id of a placed feature some assign rule or paint names. */
    @Nullable
    public String decidedFeature(PlacedFeature feature) {
        return featureIds.isEmpty() ? null : featureIds.get(feature);
    }

    public Cell cell(AllocationSystem system, int chunkX, int chunkZ) {
        int g = grids.getOrDefault(system, 1);
        int cx = Math.floorDiv(chunkX, g);
        int cz = Math.floorDiv(chunkZ, g);
        double span = g * 16;
        return system.sampleCentre() ? new Cell(cx, cz, (cx + 0.5) * span, (cz + 0.5) * span)
                : new Cell(cx, cz, cx * span + 8.0, cz * span + 8.0);
    }

    /**
     * What the chunk's system cell holds before the stock roll; null => stock roll. Exclusive systems: one pick;
     * placed features: one per assigned or painted feature.
     */
    @Nullable
    public List<Pick> picks(AllocationSystem system, int chunkX, int chunkZ) {
        if (!decides(system)) {
            return null;
        }
        Cell cell = cell(system, chunkX, chunkZ);
        if (offGround(cell)) {
            return null;
        }
        var painted = paint.get(system);
        List<Pick> held = painted == null ? null : painted.get(ChunkPos.asLong(cell.x(), cell.z()));
        List<AssignRule> rules = assign.getOrDefault(system, List.of());
        if (system.exclusive()) {
            if (held != null) {
                return held;
            }
            List<Pick> placed = quota(system, cell);
            if (placed != null) {
                return placed;
            }
            double u = AllocationHash.unit(AllocationHash.hash(seed, AllocationHash.salt(system.id()), cell.x(),
                    cell.z()));
            double acc = 0.0;
            for (AssignRule r : rules) {
                if (r.count() > 0) {
                    continue;
                }
                double p = Math.min(r.density().at(cell.sampleX(), cell.sampleZ()), 1.0);
                if (u < acc + p) {
                    return List.of(new Pick(r.pick(seed, system, cell), r.richness().at(cell.sampleX(),
                            cell.sampleZ()), false, r.index(), r.known(), -1));
                }
                acc += p;
                if (acc >= 1.0) {
                    break;
                }
            }
            return null;
        }
        List<Pick> out = held == null ? new ArrayList<>() : new ArrayList<>(held);
        for (AssignRule r : rules) {
            for (String t : r.targets()) {
                if (out.stream().anyMatch(q -> q.target().equals(t))) {
                    continue;
                }
                double u = AllocationHash.unit(AllocationHash.hash(seed, AllocationHash.salt(system.id() + "/" + t),
                        cell.x(), cell.z()));
                if (u < Math.min(r.density().at(cell.sampleX(), cell.sampleZ()), 1.0)) {
                    out.add(new Pick(t, r.richness().at(cell.sampleX(), cell.sampleZ()), false, r.index(),
                            r.known(), -1));
                }
            }
        }
        return out.isEmpty() ? null : out;
    }

    /** Systems with a rule or paint that forms map sites, by id. */
    public List<AllocationSystem> siteSystems() {
        Set<AllocationSystem> out = new HashSet<>();
        assign.forEach((system, rules) -> {
            if (rules.stream().anyMatch(r -> r.known() >= 0.0)) {
                out.add(system);
            }
        });
        paint.forEach((system, cells) -> {
            if (cells.values().stream().anyMatch(l -> l.stream().anyMatch(q -> q.known() >= 0.0))) {
                out.add(system);
            }
        });
        return out.stream().sorted(Comparator.comparing(AllocationSystem::id)).toList();
    }

    /** False => {@link #picks} at the chunk holds nothing that forms a site; skips the rules that never do. */
    public boolean mayFormSite(AllocationSystem system, int chunkX, int chunkZ) {
        Cell cell = cell(system, chunkX, chunkZ);
        if (offGround(cell)) {
            return false;
        }
        var painted = paint.get(system);
        List<Pick> held = painted == null ? null : painted.get(ChunkPos.asLong(cell.x(), cell.z()));
        if (held != null) {
            for (Pick p : held) {
                if (p.known() >= 0.0) {
                    return true;
                }
            }
            if (system.exclusive()) {
                return false;
            }
        }
        List<AssignRule> rules = assign.getOrDefault(system, List.of());
        double reach = 1.0;
        if (system.exclusive()) {
            List<Pick> placed = quota(system, cell);
            if (placed != null) {
                return placed.getFirst().known() >= 0.0;
            }
            double u = AllocationHash.unit(AllocationHash.hash(seed, AllocationHash.salt(system.id()), cell.x(),
                    cell.z()));
            double acc = 0.0;
            reach = 0.0;
            for (AssignRule r : rules) {
                acc += r.bound();
                if (r.known() >= 0.0 && r.count() == 0 && u < acc) {
                    reach = 1.0;
                    break;
                }
            }
        }
        if (reach == 0.0) {
            return false;
        }
        for (AssignRule r : rules) {
            if (r.count() == 0 && r.known() >= 0.0 && r.density().at(cell.sampleX(), cell.sampleZ()) > 0.0) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    private List<Pick> quota(AllocationSystem system, Cell cell) {
        var cells = quota.get(system);
        return cells == null ? null : cells.get(ChunkPos.asLong(cell.x(), cell.z()));
    }

    /** Cell edge of {@code system} in chunks, as compiled. */
    public int grid(AllocationSystem system) {
        return grids.getOrDefault(system, 1);
    }

    /** Every file's {@code extension} entries for this level, compiled. */
    @SuppressWarnings("unchecked")
    public <T> List<T> extension(AllocationExtension<T> extension) {
        return (List<T>) extensions.getOrDefault(extension, List.of());
    }

    /** WFLib cave fields, fixed by the pack and the seed. */
    public List<AnomalyCaveQuota.Slot> caveSlots() {
        return caveSlots;
    }

    @Nullable
    public AnomalyCaveQuota.Slot caveSlotAt(int chunkX, int chunkZ) {
        return caveSlotAt.get(ChunkPos.asLong(chunkX, chunkZ));
    }

    public int sources() {
        return sources;
    }

    public Set<String> zoneNames() {
        return zoneFields.keySet();
    }

    public double zone(String name, double x, double z) {
        return zoneFields.get(name).at(x, z);
    }

    public int ruleCount() {
        return ruleFields.size();
    }

    /** {density, richness} of rule i (file order, all files concatenated). */
    public double[] rule(int i, double x, double z) {
        Field[] f = ruleFields.get(i);
        return new double[] { f[0].at(x, z), f[1].at(x, z) };
    }

    public ResourceAllocation.Rule ruleSpec(int i) {
        return ruleSpecs.get(i);
    }

    public boolean isEmpty() {
        return sources == 0;
    }

    static AllocationIndex build(ServerLevel level) {
        Registry<ResourceAllocation> registry = level.registryAccess().registry(ResourceAllocation.REGISTRY)
                .orElse(null);
        if (registry == null) {
            return EMPTY;
        }
        List<Map.Entry<String, ResourceAllocation>> files = new ArrayList<>();
        registry.entrySet().forEach(e -> files.add(Map.entry(e.getKey().location().toString(), e.getValue())));
        return build(level.getSeed(), level.getChunkSource().randomState(), level.registryAccess(), level.dimension(),
                files, true);
    }

    /**
     * Level-free: Create World previews allocation before the level exists. {@code !strict} (editor preview, Go
     * page) => unknown targets kept, not thrown.
     */
    public static AllocationIndex build(long seed, RandomState randomState, RegistryAccess access,
            ResourceKey<Level> dimension, List<Map.Entry<String, ResourceAllocation>> files, boolean strict) {
        Map<AllocationSystem, Map<String, Target>> weights = new HashMap<>();
        Map<AllocationSystem, Target> wildcard = new HashMap<>();
        Map<AllocationSystem, List<AssignRule>> assign = new HashMap<>();
        Map<AllocationSystem, Long2ObjectOpenHashMap<List<Pick>>> paint = new HashMap<>();
        Map<AllocationSystem, Integer> grids = new HashMap<>();
        AllocationSystems.all().stream().filter(s -> s.grid() > 1).forEach(s -> grids.put(s, s.grid()));
        Set<String> decidedFeatures = new HashSet<>();
        Map<AllocationExtension<?>, List<Object>> extensions = new HashMap<>();
        List<AnomalyCaveQuota.Slot> caveSlots = new ArrayList<>();
        PlanetShape planet = PlanetShapes.of(randomState);
        Compiler compiler = new Compiler(seed, randomState, planet, access.registryOrThrow(Registries.DENSITY_FUNCTION));
        int sources = 0;
        Map<String, Field> allZones = new HashMap<>();
        List<Field[]> allRules = new ArrayList<>();
        List<ResourceAllocation.Rule> allSpecs = new ArrayList<>();

        for (var entry : files) {
            if (entry.getValue().dimension() == dimension) {
                entry.getValue().grids().forEach((id, size) -> {
                    AllocationSystem system = AllocationSystems.byId(id);
                    if (system == null) {
                        throw new IllegalStateException(entry.getKey() + ": grids names unknown system " + id);
                    }
                    grids.put(system, size);
                });
            }
        }
        for (var entry : files) {
            ResourceAllocation allocation = entry.getValue();
            if (allocation.dimension() != dimension) {
                continue;
            }
            sources++;
            String source = entry.getKey();
            Map<String, Field> compiled = new HashMap<>();
            for (String name : allocation.zones().keySet()) {
                compiler.zone(source, name, allocation.zones(), compiled, new HashSet<>(), false);
            }
            List<Field> continents = allocation.continents().stream()
                    .map(id -> compiler.sample(source, id, 0)).toList();
            for (int i = 0; i < allocation.rules().size(); i++) {
                ResourceAllocation.Rule rule = allocation.rules().get(i);
                Field density = chain(source, rule, rule.base(), compiled, false);
                Field richness = chain(source, rule, rule.richness(), compiled, true);
                if (rule.known().isPresent() && !rule.assign()) {
                    throw new IllegalStateException(source + ": rule " + rule.targets() + ": known needs mode assign");
                }
                if (rule.count().isPresent() && (!rule.assign() || !rule.system().exclusive())) {
                    throw new IllegalStateException(source + ": rule " + rule.targets()
                            + ": count needs mode assign and an exclusive system");
                }
                if (rule.spacing().isPresent() && rule.count().isEmpty()) {
                    throw new IllegalStateException(source + ": rule " + rule.targets() + ": spacing needs count");
                }
                allRules.add(new Field[] { density, richness });
                allSpecs.add(rule);
                if (rule.assign()) {
                    for (String target : rule.targets()) {
                        if (target.isEmpty() && rule.system().exclusive()) {
                            continue;
                        }
                        if (checkTarget(access, strict, source, rule.system(), target)
                                && rule.system() == PlacedFeatures.SYSTEM) {
                            decidedFeatures.add(target);
                        }
                    }
                    Field select = rule.select().map(z -> compiled(source, compiled, z)).orElse(null);
                    double bound = 0.0;
                    if (rule.count().isEmpty()) {
                        bound = rule.base();
                        for (var layer : rule.layers()) {
                            bound = Math.max(bound, layer.weight());
                        }
                    }
                    assign.computeIfAbsent(rule.system(), s -> new ArrayList<>()).add(new AssignRule(i,
                            rule.targets(), cumulative(rule), density, richness, select,
                            rule.known().orElse(-1.0), rule.count().orElse(0), rule.spacing().orElse(0.0),
                            Math.clamp(bound, 0.0, 1.0), continents));
                    continue;
                }
                for (String target : rule.targets()) {
                    Target t;
                    if (target.equals("*")) {
                        t = wildcard.computeIfAbsent(rule.system(), s -> new Target());
                    } else {
                        checkTarget(access, strict, source, rule.system(), target);
                        t = weights.computeIfAbsent(rule.system(), s -> new HashMap<>())
                                .computeIfAbsent(target, k -> new Target());
                    }
                    t.density.add(density);
                    t.richness.add(richness);
                }
            }
            allZones.putAll(compiled);
            for (var spec : allocation.paint()) {
                if (!spec.target().isEmpty()) {
                    if (checkTarget(access, strict, source, spec.system(), spec.target())
                            && spec.system() == PlacedFeatures.SYSTEM) {
                        decidedFeatures.add(spec.target());
                    }
                }
                double known = spec.target().isEmpty() ? -1.0 : spec.known().map(k -> k ? 1.0 : 0.0).orElse(-1.0);
                Pick pick = new Pick(spec.target(), spec.richness(), true, -1, known, -1);
                var cells = paint.computeIfAbsent(spec.system(), s -> new Long2ObjectOpenHashMap<>());
                int g = grids.getOrDefault(spec.system(), 1);
                for (List<Integer> chunk : spec.chunks()) {
                    long key = ChunkPos.asLong(Math.floorDiv(chunk.get(0), g), Math.floorDiv(chunk.get(1), g));
                    if (spec.system().exclusive()) {
                        cells.put(key, List.of(pick));
                    } else {
                        List<Pick> list = new ArrayList<>(cells.getOrDefault(key, List.of()));
                        list.removeIf(q -> q.target().equals(spec.target()));
                        list.add(pick);
                        cells.put(key, List.copyOf(list));
                    }
                }
            }
            allocation.extensions().forEach((key, entries) -> {
                AllocationExtension<?> ext = AllocationExtensions.REGISTRY.require(
                        Ids.withDefaultNamespace(key));
                extensions.computeIfAbsent(ext, e -> new ArrayList<>())
                        .addAll(ext.compile(source, entries, dimension, access, strict));
            });
            for (var spec : allocation.anomalyCaves()) {
                Field zone = spec.zone().map(z -> compiled(source, compiled, z)).orElse(null);
                for (var slot : AnomalyCaveQuota.allocate(spec, seed, (x, z) -> zone == null || zone.at(x, z) >= 0.5,
                        planet)) {
                    caveSlots.add(new AnomalyCaveQuota.Slot(caveSlots.size(), slot.chunkX(), slot.chunkZ(),
                            slot.tier(), slot.artefacts(), slot.seed()));
                }
            }
        }
        if (sources == 0) {
            return EMPTY;
        }
        checkGrids(grids, assign.keySet(), paint.keySet());

        // wildcard fields fold into every named target; unnamed targets read the wildcard directly
        wildcard.forEach((system, any) -> {
            Map<String, Target> named = weights.get(system);
            if (named != null) {
                named.replaceAll((target, t) -> t.with(any));
            }
        });
        IdentityHashMap<PlacedFeature, Target> features = new IdentityHashMap<>();
        IdentityHashMap<PlacedFeature, String> featureIds = new IdentityHashMap<>();
        Registry<PlacedFeature> placed = access.registryOrThrow(Registries.PLACED_FEATURE);
        weights.getOrDefault(PlacedFeatures.SYSTEM, Map.of()).forEach((target, t) ->
                features.put(placed.get(Ids.parse(target)), t));
        Target anyFeature = wildcard.get(PlacedFeatures.SYSTEM);
        if (anyFeature != null) {
            placed.forEach(f -> features.putIfAbsent(f, anyFeature));
        }
        decidedFeatures.forEach(id -> featureIds.put(placed.get(Ids.parse(id)), id));
        AllocationIndex index = new AllocationIndex(seed, weights, wildcard, assign, paint, grids, features,
                featureIds, Map.copyOf(extensions), List.copyOf(caveSlots), sources);
        index.planet = planet;
        index.zoneFields = allZones;
        index.ruleFields = allRules;
        index.ruleSpecs = allSpecs;
        index.placeQuotas(access, dimension);
        return index;
    }

    /** {@code count} rules, file order; painted and already taken cells are no candidates. */
    private void placeQuotas(RegistryAccess access, ResourceKey<Level> dimension) {
        MapSnapshot.Zone area = null;
        int placed = 0;
        for (AllocationSystem system : assign.keySet().stream()
                .sorted(Comparator.comparing(AllocationSystem::id)).toList()) {
            for (AssignRule r : assign.get(system)) {
                if (r.count() == 0) {
                    continue;
                }
                String label = "rule " + r.targets() + " count " + r.count();
                if (area == null) {
                    area = Optional.of(dimension).filter(Level.OVERWORLD::equals)
                            .flatMap(d -> MapSnapshot.zone(access, planet))
                            .orElseThrow(() -> new IllegalStateException(label + ": needs an overworld with a "
                                    + "zone_distance density function"));
                }
                placed = place(system, r, area, label, placed);
            }
        }
    }

    private int place(AllocationSystem system, AssignRule r, MapSnapshot.Zone area, String label, int first) {
        int g = grid(system);
        int minX = (int) Math.round(area.x() - area.halfX());
        int minZ = (int) Math.round(area.z() - area.halfZ());
        int maxX = (int) Math.round(area.x() + area.halfX());
        int maxZ = (int) Math.round(area.z() + area.halfZ());
        int x1 = Math.floorDiv(minX, g * 16);
        int z1 = Math.floorDiv(minZ, g * 16);
        int w = Math.floorDiv(maxX, g * 16) - x1 + 1;
        int h = Math.floorDiv(maxZ, g * 16) - z1 + 1;
        double offset = system.sampleCentre() ? g * 8.0 : 8.0;
        String name = system.id() + "/" + String.join(",", r.targets());
        long base = RandomSupport.mixStafford13(seed ^ AllocationHash.salt("count/" + name));
        var held = paint.get(system);
        var taken = quota.computeIfAbsent(system, s -> new Long2ObjectOpenHashMap<>());
        List<int[]> cells = SpacedDarts.place(base, x1, z1, w, h, r.count(), Math.max(r.spacing(), 1.0),
                TRIES_PER_PLACE, c -> c * (g * 16.0) + offset, (cx, cz, x, z) -> {
                    long key = ChunkPos.asLong(cx, cz);
                    return x >= minX && x <= maxX && z >= minZ && z <= maxZ && !taken.containsKey(key)
                            && (planet == null || planet.onFace((int) Math.floor(x), (int) Math.floor(z)))
                            && (held == null || !held.containsKey(key)) && r.density().at(x, z) > 0.0;
                }, Math.max(r.continents().size(), 1), (x, z) -> continent(r.continents(), x, z),
                planet == null ? SpacedDarts.Metric.FLAT : planet::distance);
        if (cells.size() < r.count()) {
            throw new IllegalStateException(label + ": only " + cells.size() + " places fit (spacing "
                    + r.spacing() + ")");
        }
        long salt = AllocationHash.salt("count-known/" + name);
        List<Integer> order = new ArrayList<>(IntStream.range(0, cells.size()).boxed().toList());
        order.sort((a, b) -> Long.compareUnsigned(AllocationHash.hash(seed, salt, a, 0),
                AllocationHash.hash(seed, salt, b, 0)));
        Set<Integer> shown = new HashSet<>(order.subList(0,
                (int) Math.round(Math.max(r.known(), 0.0) * r.count())));
        for (int i = 0; i < cells.size(); i++) {
            Cell cell = cell(system, cells.get(i)[0] * g, cells.get(i)[1] * g);
            double k = r.known() < 0.0 ? -1.0 : shown.contains(i) ? 1.0 : 0.0;
            taken.put(ChunkPos.asLong(cell.x(), cell.z()), List.of(new Pick(r.pick(seed, system, cell),
                    r.richness().at(cell.sampleX(), cell.sampleZ()), false, r.index(), k, first + i)));
        }
        return first + cells.size();
    }

    private static int continent(List<Field> continents, double x, double z) {
        int best = 0;
        double top = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < continents.size(); i++) {
            double v = continents.get(i).at(x, z);
            if (v > top) {
                top = v;
                best = i;
            }
        }
        return best;
    }

    /** Cell geometry the pack was authored against must be the live geometry, or every cell lands elsewhere. */
    private static void checkGrids(Map<AllocationSystem, Integer> grids, Set<AllocationSystem> assigned,
            Set<AllocationSystem> painted) {
        grids.forEach((system, size) -> {
            if ((assigned.contains(system) || painted.contains(system)) && size != system.liveGrid()) {
                throw new IllegalStateException("resource allocation assumes " + system.id() + " cells of " + size +
                        " chunks; the generator uses " + system.liveGrid());
            }
        });
    }

    private static double[] cumulative(ResourceAllocation.Rule rule) {
        int n = rule.targets().size();
        List<Double> shares = rule.shares().orElse(null);
        if (shares != null && shares.size() != n) {
            throw new IllegalStateException("rule " + rule.targets() + ": " + shares.size() + " shares");
        }
        double total = 0.0;
        for (int k = 0; k < n; k++) {
            total += shares != null ? shares.get(k) : 1.0;
        }
        double[] out = new double[n];
        double acc = 0.0;
        for (int k = 0; k < n; k++) {
            acc += shares != null ? shares.get(k) : 1.0;
            out[k] = acc / total;
        }
        return out;
    }

    private static Field compiled(String source, Map<String, Field> zones, String name) {
        Field f = zones.get(name);
        if (f == null) {
            throw new IllegalStateException(source + ": unknown zone " + name);
        }
        return f;
    }

    /** m = base; per layer m = lerp(m, value, zone); m >= 0. Richness chain skips layers without one. */
    private static Field chain(String source, ResourceAllocation.Rule rule, double base, Map<String, Field> zones,
            boolean richness) {
        List<Field> fields = new ArrayList<>();
        List<Double> values = new ArrayList<>();
        for (var layer : rule.layers()) {
            Field f = compiled(source, zones, layer.zone());
            if (richness) {
                if (layer.richness().isEmpty()) {
                    continue;
                }
                values.add(layer.richness().get());
            } else {
                values.add(layer.weight());
            }
            fields.add(f);
        }
        int n = fields.size();
        Field[] fs = fields.toArray(Field[]::new);
        double[] vs = values.stream().mapToDouble(Double::doubleValue).toArray();
        return (x, z) -> {
            double m = base;
            for (int i = 0; i < n; i++) {
                double t = fs[i].at(x, z);
                m += (vs[i] - m) * t;
            }
            return Math.max(0.0, m);
        };
    }

    private record Compiler(long seed, RandomState randomState, @Nullable PlanetShape planet, Registry<DensityFunction> functions) {

        Field zone(String source, String name, Map<String, Zone> zones, Map<String, Field> compiled,
                Set<String> visiting, boolean warped) {
            Field done = compiled.get(name);
            if (done != null && !warped) {
                return done;
            }
            Zone zone = zones.get(name);
            if (zone == null) {
                throw new IllegalStateException(source + ": unknown zone " + name);
            }
            if (!visiting.add(name)) {
                throw new IllegalStateException(source + ": zone cycle through " + name);
            }
            Field field = build(source, name, zone, zones, compiled, visiting, warped);
            visiting.remove(name);
            if (!warped) {
                compiled.put(name, field);
            }
            return field;
        }

        private Field[] parts(String source, List<String> names, Map<String, Zone> zones,
                Map<String, Field> compiled, Set<String> visiting, boolean warped) {
            Field[] parts = new Field[names.size()];
            for (int i = 0; i < parts.length; i++) {
                parts[i] = zone(source, names.get(i), zones, compiled, visiting, warped);
            }
            return parts;
        }

        private Field build(String source, String name, Zone zone, Map<String, Zone> zones,
                Map<String, Field> compiled, Set<String> visiting, boolean warped) {
            return switch (zone) {
                case Zone.Circle c when planet != null -> (x, z) -> Zone.ramp(planet.distance(x, z, c.x(), c.z())
                        - c.radius(), c.falloff());
                case Zone.Circle c -> (x, z) -> Zone.ramp(AllocationHash.dist(x - c.x(), z - c.z()) - c.radius(),
                        c.falloff());
                case Zone.Rect r -> (x, z) -> {
                    double dx = Math.max(r.minX() - x, x - r.maxX());
                    double dz = Math.max(r.minZ() - z, z - r.maxZ());
                    double outside = dx > 0 && dz > 0 ? AllocationHash.dist(dx, dz) : Math.max(dx, dz);
                    return Zone.ramp(outside, r.falloff());
                };
                case Zone.Density d -> {
                    if (warped) {
                        throw new IllegalStateException(source + ": zone " + name + " reads density under a warp");
                    }
                    yield density(source, d);
                }
                case Zone.Noise n -> {
                    NormalNoise noise = noise(source, n.noise(), n.seed().orElse(name));
                    double s = n.xzScale();
                    boolean thresholded = n.min().isPresent() || n.max().isPresent();
                    Band band = new Band(n.min(), n.max(), n.falloff());
                    yield (x, z) -> {
                        double[] p = point(x, z, s);
                        double v = noise.getValue(p[0], p[1], p[2]);
                        return thresholded ? band.at(v) : Math.min(Math.max((v + 1.0) * 0.5, 0.0), 1.0);
                    };
                }
                case Zone.Cells c -> {
                    if (c.size() <= 0) {
                        throw new IllegalStateException(source + ": zone " + name + " cells size must be > 0");
                    }
                    long salt = AllocationHash.salt(c.seed().orElse(name));
                    boolean thresholded = c.min().isPresent() || c.max().isPresent();
                    double lo = c.min().orElse(0.0);
                    double hi = c.max().orElse(1.0);
                    yield (x, z) -> {
                        double[] cell = planet == null ? AllocationHash.cell(seed, salt, c.size(), c.jitter(), x, z)
                                : AllocationHash.cell(seed, salt, c.size(), c.jitter(), point(x, z, 1.0));
                        if (!thresholded) {
                            return cell[0];
                        }
                        if (cell[0] < lo || cell[0] >= hi) {
                            return 0.0;
                        }
                        return Zone.ramp(c.falloff() - cell[1], c.falloff());
                    };
                }
                case Zone.Combine cb -> {
                    Field[] parts = parts(source, cb.zones(), zones, compiled, visiting, warped);
                    List<Double> ws = cb.weights().orElse(null);
                    if (ws != null && ws.size() != parts.length) {
                        throw new IllegalStateException(source + ": zone " + name + " has " + ws.size() +
                                " weights for " + parts.length + " zones");
                    }
                    double[] w = new double[parts.length];
                    for (int k = 0; k < w.length; k++) {
                        w[k] = ws != null ? ws.get(k) : 1.0;
                    }
                    yield switch (cb.type()) {
                        case "intersect" -> (x, z) -> {
                            double m = 1.0;
                            for (int k = 0; k < parts.length && m > 0.0; k++) {
                                m = Math.min(m, parts[k].at(x, z));
                            }
                            return m;
                        };
                        case "union" -> (x, z) -> {
                            double m = 0.0;
                            for (Field p : parts) {
                                m = Math.max(m, p.at(x, z));
                            }
                            return m;
                        };
                        case "multiply" -> (x, z) -> {
                            double m = 1.0;
                            for (int k = 0; k < parts.length && m != 0.0; k++) {
                                m *= parts[k].at(x, z);
                            }
                            return m;
                        };
                        case "add" -> (x, z) -> {
                            double m = 0.0;
                            for (Field p : parts) {
                                m += p.at(x, z);
                            }
                            return Math.min(m, 1.0);
                        };
                        default -> (x, z) -> {
                            double m = 0.0;
                            double sum = 0.0;
                            for (int k = 0; k < parts.length; k++) {
                                m += w[k] * parts[k].at(x, z);
                                sum += w[k];
                            }
                            return sum <= 0.0 ? 0.0 : m / sum;
                        };
                    };
                }
                case Zone.Subtract sb -> {
                    Field inner = zone(source, sb.zone(), zones, compiled, visiting, warped);
                    Field[] minus = parts(source, sb.subtract(), zones, compiled, visiting, warped);
                    yield (x, z) -> {
                        double m = inner.at(x, z);
                        for (Field p : minus) {
                            m -= p.at(x, z);
                        }
                        return Math.max(m, 0.0);
                    };
                }
                case Zone.Invert inv -> {
                    Field inner = zone(source, inv.zone(), zones, compiled, visiting, warped);
                    yield (x, z) -> 1.0 - inner.at(x, z);
                }
                case Zone.Remap rm -> {
                    if (rm.low() == rm.high()) {
                        throw new IllegalStateException(source + ": zone " + name + " remap low == high");
                    }
                    Field inner = zone(source, rm.zone(), zones, compiled, visiting, warped);
                    yield (x, z) -> Zone.smooth(Math.min(Math.max((inner.at(x, z) - rm.low()) /
                            (rm.high() - rm.low()), 0.0), 1.0));
                }
                case Zone.Warp wp -> {
                    Field inner = zone(source, wp.zone(), zones, compiled, visiting, true);
                    String s = wp.seed().orElse(name);
                    NormalNoise nx = noise(source, wp.noise(), s + "/x");
                    NormalNoise nz = noise(source, wp.noise(), s + "/z");
                    double scale = wp.xzScale();
                    double amp = wp.amplitude();
                    if (planet != null) {
                        NormalNoise ny = noise(source, wp.noise(), s + "/y");
                        yield (x, z) -> {
                            double[] p = point(x, z, scale);
                            double k = amp / planet.radius();
                            double[] d = planet.direction(x, z);
                            double[] at = planet.column(new double[] { d[0] + k * nx.getValue(p[0], p[1], p[2]),
                                    d[1] + k * ny.getValue(p[0], p[1], p[2]), d[2] + k * nz.getValue(p[0], p[1], p[2]) });
                            return inner.at(at[0], at[1]);
                        };
                    }
                    yield (x, z) -> {
                        double sx = x * scale;
                        double sz = z * scale;
                        return inner.at(x + amp * nx.getValue(sx, 0.0, sz), z + amp * nz.getValue(sx, 0.0, sz));
                    };
                }
            };
        }

        /** Where a noise is read: (x, 0, z) times scale; on a planet the place on its ball. */
        private double[] point(double x, double z, double scale) {
            if (planet == null) {
                return new double[] { x * scale, 0.0, z * scale };
            }
            double[] d = planet.direction(x, z);
            double r = planet.radius() * scale;
            return new double[] { d[0] * r, d[1] * r, d[2] * r };
        }

        private NormalNoise noise(String source, Either<ResourceLocation, Zone.InlineNoise> spec, String seed) {
            return spec.map(
                    id -> randomState.getOrCreateNoise(ResourceKey.create(Registries.NOISE, id)),
                    inline -> NormalNoise.create(randomState.getOrCreateRandomFactory(WorldSystem.id("resource_zone"))
                            .fromHashOf(seed), new NormalNoise.NoiseParameters(inline.firstOctave(),
                                    inline.amplitudes())));
        }

        private Field density(String source, Zone.Density d) {
            Field raw = sample(source, d.function(), d.y());
            Band band = new Band(d.min(), d.max(), d.falloff());
            return (x, z) -> band.at(raw.at(x, z));
        }

        Field sample(String source, ResourceLocation id, int y) {
            Holder<DensityFunction> holder = functions
                    .getHolder(ResourceKey.create(Registries.DENSITY_FUNCTION, id))
                    .orElseThrow(() -> new IllegalStateException(source + ": unknown density function " + id));
            DensityFunction function = PlanetShapes.onSphere(randomState, holder.value())
                    .mapAll(new Wiring(randomState));
            return (x, z) -> function.compute(new DensityFunction.SinglePointContext((int) Math.floor(x), y,
                    (int) Math.floor(z)));
        }
    }

    /** Ramps in from min and max; absent side unbounded. */
    private record Band(Optional<Double> min, Optional<Double> max, double falloff) {

        double at(double v) {
            double m = 1.0;
            if (min.isPresent()) {
                m *= Zone.ramp(min.get() - v, falloff);
            }
            if (max.isPresent()) {
                m *= Zone.ramp(v - max.get(), falloff);
            }
            return m;
        }
    }

    private static boolean checkTarget(RegistryAccess access, boolean strict, String source, AllocationSystem system,
            String target) {
        boolean known = system.knows(access, target);
        if (!known && strict) {
            throw new IllegalStateException(source + ": unknown " + system.id() + " target " + target);
        }
        return known;
    }

    /** {@link RandomState}'s private noise wiring, reproduced for functions outside the noise router. */
    public record Wiring(RandomState randomState) implements DensityFunction.Visitor {

        @Override
        public DensityFunction apply(DensityFunction function) {
            if (function instanceof DensityFunctions.HolderHolder holder) {
                return holder.function().value();
            }
            if (function instanceof DensityFunctions.MarkerOrMarked marker) {
                return marker.wrapped();
            }
            if (function instanceof BlendedNoise) {
                // TODO: seed like RandomState if a zone ever needs it. end_islands likewise, unchecked (protected).
                throw new IllegalStateException("resource zones cannot sample " + function.getClass().getSimpleName());
            }
            return function;
        }

        @Override
        public DensityFunction.NoiseHolder visitNoise(DensityFunction.NoiseHolder noise) {
            var key = noise.noiseData().unwrapKey()
                    .orElseThrow(() -> new IllegalStateException("resource zones need registered noises"));
            return new DensityFunction.NoiseHolder(noise.noiseData(), randomState.getOrCreateNoise(key));
        }
    }
}
