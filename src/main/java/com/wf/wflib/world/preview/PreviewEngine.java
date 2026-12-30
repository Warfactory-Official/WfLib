package com.wf.wflib.world.preview;

import com.google.common.collect.MapMaker;

import com.wf.wflib.world.WorldSystem;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseRouter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import com.wf.wflib.platform.ids.Ids;

/**
 * Compiled preview of one {@link PreviewSource}: CPU tiles, exact column inspection, biome palette. Backend-free
 * part of the GPU path too ({@link #program}, {@link #biomeIndex}).
 */
public final class PreviewEngine {

    /** Field y = climate sample y (surface quart). */
    public static final int SURFACE = Integer.MIN_VALUE;
    public static final String NO_FIELD = "";
    public static final ResourceLocation UNKNOWN = Ids.withDefaultNamespace("plains");

    public static final Map<String, Function<NoiseRouter, DensityFunction>> ROUTER = new LinkedHashMap<>();

    static {
        ROUTER.put("temperature", NoiseRouter::temperature);
        ROUTER.put("vegetation", NoiseRouter::vegetation);
        ROUTER.put("continents", NoiseRouter::continents);
        ROUTER.put("erosion", NoiseRouter::erosion);
        ROUTER.put("depth", NoiseRouter::depth);
        ROUTER.put("ridges", NoiseRouter::ridges);
        ROUTER.put("final_density", NoiseRouter::finalDensity);
        ROUTER.put("initial_density_without_jaggedness", NoiseRouter::initialDensityWithoutJaggedness);
        ROUTER.put("barrier", NoiseRouter::barrierNoise);
        ROUTER.put("fluid_level_floodedness", NoiseRouter::fluidLevelFloodednessNoise);
        ROUTER.put("fluid_level_spread", NoiseRouter::fluidLevelSpreadNoise);
        ROUTER.put("lava", NoiseRouter::lavaNoise);
        ROUTER.put("vein_toggle", NoiseRouter::veinToggle);
        ROUTER.put("vein_ridged", NoiseRouter::veinRidged);
        ROUTER.put("vein_gap", NoiseRouter::veinGap);
    }

    public static final ForkJoinPool POOL = new ForkJoinPool(Math.max(1,
            Runtime.getRuntime().availableProcessors() - 1), pool -> {
                ForkJoinWorkerThread t = ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(pool);
                t.setName("wflib-preview-" + t.getPoolIndex());
                t.setDaemon(true);
                t.setPriority(Thread.MIN_PRIORITY + 1);
                return t;
            }, null, false);

    public final PreviewSource src;
    public final int minY;
    public final int height;
    public final int cellHeight;
    public final int cellWidth;
    private final DfGraph g = new DfGraph();
    private final DfLowering lowering = new DfLowering(g);
    private final int finalRoot;
    private final int[] climateRoots;
    private final Map<String, VmProgram> programs = new ConcurrentHashMap<>();
    private final List<Holder<Biome>> palette = new ArrayList<>();
    private final Map<Holder<Biome>, Integer> paletteIndex = new ConcurrentHashMap<>();
    /** By thread. No ThreadLocal: a worker holds its engine, and the pool's threads would hold every engine there was. */
    private final Map<Thread, Worker> workers = new MapMaker().weakKeys().makeMap();
    @org.jetbrains.annotations.Nullable
    private final AllocationLayer allocation;

    /** Registry DFs wired at {@link #captureRegistryFields} time; absent => wired from the registry on demand. */
    private final Map<String, net.minecraft.world.level.levelgen.DensityFunction> captured =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** Wire every registry DF now: holders mutated later (lithostitched wrap undo) no longer reach field views. */
    public void captureRegistryFields() {
        src.registries().registry(Registries.DENSITY_FUNCTION).ifPresent(r -> r.entrySet().forEach(e ->
                captured.put(e.getKey().location().toString(), src.onSphere(e.getValue()).mapAll(src.wiring()))));
    }

    public PreviewEngine(PreviewSource src) {
        this.src = src;
        this.minY = src.noise().minY();
        this.height = src.noise().height();
        this.cellHeight = src.noise().getCellHeight();
        this.cellWidth = src.noise().getCellWidth();
        long started = System.nanoTime();
        NoiseRouter router = src.router();
        finalRoot = lowering.lower(router.finalDensity(), true);
        climateRoots = new int[] { lowering.lower(router.temperature(), true),
                lowering.lower(router.vegetation(), true), lowering.lower(router.continents(), true),
                lowering.lower(router.erosion(), true), lowering.lower(router.depth(), true),
                lowering.lower(router.ridges(), true) };
        VmProgram base = program(NO_FIELD);
        allocation = AllocationLayer.of(src);
        WorldSystem.LOGGER.info("Worldgen preview {} compiled in {} ms: {}", src.label(),
                (System.nanoTime() - started) / 1_000_000L, base.summary());
    }

    /** Router targets as {@code router/<name>}, then every registered density function. */
    public List<String> fieldIds() {
        List<String> out = new ArrayList<>();
        ROUTER.keySet().forEach(k -> out.add("router/" + k));
        if (allocation != null) {
            out.addAll(allocation.ids());
        }
        src.registries().registry(Registries.DENSITY_FUNCTION).ifPresent(r -> r.keySet().stream()
                .map(Object::toString).sorted().forEach(out::add));
        return out;
    }

    public VmProgram program(String field) {
        if (AllocationLayer.is(field)) {
            field = NO_FIELD;
        }
        VmProgram have = programs.get(field);
        if (have != null) {
            return have;
        }
        String key = field;
        synchronized (g) {
            return programs.computeIfAbsent(key, f -> VmCompiler.compile(g, finalRoot, climateRoots,
                    f.isEmpty() ? -1 : lowerField(f), lowering.unsupported));
        }
    }

    private int lowerField(String id) {
        if (id.startsWith("router/")) {
            var accessor = ROUTER.get(id.substring("router/".length()));
            if (accessor == null) {
                throw new IllegalArgumentException("unknown router target " + id);
            }
            return lowering.lower(accessor.apply(src.router()), false);
        }
        var wired = captured.get(id);
        if (wired != null) {
            return lowering.lower(wired, false);
        }
        var registry = src.registries().registryOrThrow(Registries.DENSITY_FUNCTION);
        var holder = registry.getHolder(Ids.parse(id))
                .orElseThrow(() -> new IllegalArgumentException("unknown density function " + id));
        return lowering.lower(src.onSphere(holder.value()).mapAll(src.wiring()), false);
    }

    public synchronized List<ResourceLocation> palette() {
        return palette.stream().map(b -> b.unwrapKey().map(ResourceKey::location).orElse(UNKNOWN)).toList();
    }

    public static <T> CompletableFuture<T> async(Supplier<T> task) {
        return CompletableFuture.supplyAsync(task, POOL);
    }

    /** GPU output ({@code vm.comp} layout, 8 floats per apron sample) -> tile; biome lookups on the pool. */
    public PreviewTile assemble(int level, int tx, int tz, String field, int fieldY, float[] out, String backend,
            long micros) {
        AllocationLayer.Sampler alloc = allocSampler(field);
        AllocationLayer.Labels labels = new AllocationLayer.Labels();
        boolean hasField = program(field).hasField || alloc != null;
        int spacing = cellWidth << level;
        int x0 = (tx * PreviewTile.SIZE - 1) * spacing;
        int z0 = (tz * PreviewTile.SIZE - 1) * spacing;
        int span = PreviewTile.SPAN;
        short[] heights = new short[span * span];
        for (int i = 0; i < heights.length; i++) {
            heights[i] = (short) out[i * 8];
        }
        short[] biomes = new short[PreviewTile.SIZE * PreviewTile.SIZE];
        float[] values = hasField ? new float[biomes.length] : null;
        POOL.submit(() -> IntStream.range(0, PreviewTile.SIZE).parallel().forEach(j -> {
            for (int i = 0; i < PreviewTile.SIZE; i++) {
                int s = ((j + 1) * span + i + 1) * 8;
                int at = j * PreviewTile.SIZE + i;
                int cy = climateY((int) out[s]);
                biomes[at] = (short) biomeIndex(x0 + (i + 1) * spacing, cy, z0 + (j + 1) * spacing, out[s + 1],
                        out[s + 2], out[s + 3], out[s + 4], out[s + 5], out[s + 6]);
                if (alloc != null) {
                    values[at] = alloc.at(x0 + (i + 1) * spacing, z0 + (j + 1) * spacing, labels);
                } else if (values != null) {
                    values[at] = out[s + 7];
                }
            }
        })).join();
        return new PreviewTile(level, tx, tz, spacing, heights, biomes, palette(), values,
                alloc != null && field.startsWith(AllocationLayer.PREFIX + "pick/") ? labels.list() : null, field,
                fieldY, backend, micros);
    }

    public int paletteIndex(Holder<Biome> biome) {
        Integer have = paletteIndex.get(biome);
        if (have != null) {
            return have;
        }
        synchronized (this) {
            return paletteIndex.computeIfAbsent(biome, b -> {
                palette.add(b);
                return palette.size() - 1;
            });
        }
    }

    public int climateY(int surface) {
        return Math.max(surface, minY) & ~3;
    }

    /** Biome at block (x, y, z) for climate {temperature, vegetation, continents, erosion, depth, ridges}. */
    public int biomeIndex(int x, int y, int z, double t, double h, double c, double e, double d, double w) {
        Worker wk = worker(program(NO_FIELD));
        return paletteIndex(wk.biome(x, y, z, t, h, c, e, d, w));
    }

    private Worker worker(VmProgram p) {
        Worker w = workers.get(Thread.currentThread());
        if (w == null || w.vm.p != p) {
            w = new Worker(p);
            workers.put(Thread.currentThread(), w);
        }
        return w;
    }

    /** CPU tile; {@code field} empty => none. */
    public PreviewTile tile(int level, int tx, int tz, String field, int fieldY) {
        return tile(level, tx, tz, field, fieldY, POOL);
    }

    public PreviewTile tile(int level, int tx, int tz, String field, int fieldY, ForkJoinPool pool) {
        long started = System.nanoTime();
        VmProgram p = program(field);
        int spacing = cellWidth << level;
        int x0 = (tx * PreviewTile.SIZE - 1) * spacing;
        int z0 = (tz * PreviewTile.SIZE - 1) * spacing;
        int span = PreviewTile.SPAN;
        short[] heights = new short[span * span];
        short[] biomes = new short[PreviewTile.SIZE * PreviewTile.SIZE];
        AllocationLayer.Sampler alloc = allocSampler(field);
        AllocationLayer.Labels labels = new AllocationLayer.Labels();
        float[] values = p.hasField || alloc != null ? new float[biomes.length] : null;
        pool.submit(() -> IntStream.range(0, span).parallel().forEach(j -> {
            Worker w = worker(p);
            for (int i = 0; i < span; i++) {
                boolean inner = i > 0 && j > 0 && i <= PreviewTile.SIZE && j <= PreviewTile.SIZE;
                int x = x0 + i * spacing;
                int z = z0 + j * spacing;
                int h = w.column(x, z);
                heights[j * span + i] = (short) h;
                if (!inner) {
                    continue;
                }
                int at = (j - 1) * PreviewTile.SIZE + i - 1;
                int cy = climateY(h);
                w.climate(cy);
                biomes[at] = (short) paletteIndex(w.biome(x, cy, z));
                if (alloc != null) {
                    values[at] = alloc.at(x, z, labels);
                } else if (values != null) {
                    values[at] = (float) w.field(fieldY == SURFACE ? cy : fieldY);
                }
            }
        })).join();
        return new PreviewTile(level, tx, tz, spacing, heights, biomes, palette(), values,
                alloc != null && field.startsWith(AllocationLayer.PREFIX + "pick/") ? labels.list() : null, field,
                fieldY, "cpu", (System.nanoTime() - started) / 1000L);
    }

    @org.jetbrains.annotations.Nullable
    private AllocationLayer.Sampler allocSampler(String field) {
        if (!AllocationLayer.is(field)) {
            return null;
        }
        if (allocation == null) {
            throw new IllegalArgumentException("no resource allocation in " + src.label());
        }
        return allocation.sampler(field);
    }

    /** ids at block points (floored), plain compute at y: Go {@code terrain.Points}. Result [id][point]. */
    public double[][] points(List<String> ids, double[] x, double[] z, int y) {
        double[][] out = new double[ids.size()][x.length];
        for (int k = 0; k < ids.size(); k++) {
            VmProgram p = program(ids.get(k));
            double[] dst = out[k];
            int chunk = 256;
            POOL.submit(() -> IntStream.range(0, (x.length + chunk - 1) / chunk).parallel().forEach(c -> {
                Worker w = worker(p);
                double[] r = w.vm.r;
                for (int i = c * chunk; i < Math.min(x.length, (c + 1) * chunk); i++) {
                    r[0] = Math.floor(x[i]);
                    r[1] = y;
                    r[2] = Math.floor(z[i]);
                    w.vm.run(VmProgram.COLUMN);
                    dst[i] = w.field(y);
                }
            })).join();
        }
        return out;
    }

    public record Column(int x, int z, int height, Holder<Biome> biome, double[] climate, double field,
            List<String> notes) {}

    /** Exact single column (double precision). */
    public Column inspect(int x, int z, String field, int fieldY) {
        Worker w = worker(program(field));
        int h = w.column(x, z);
        int cy = climateY(h);
        double[] climate = w.climate(cy).clone();
        Holder<Biome> biome = w.biome(x, cy, z);
        AllocationLayer.Sampler alloc = allocSampler(field);
        double f = alloc != null ? alloc.at(x, z, new AllocationLayer.Labels())
                : w.vm.p.hasField ? w.field(fieldY == SURFACE ? cy : fieldY) : Double.NaN;
        return new Column(x, z, h, biome, climate, f, allocation != null ? allocation.describe(x, z) : List.of());
    }

    /** Top solid y at the terrain cell corner nearest to a column, exact there; ~1/900 of the generator's own answer. Any thread. */
    public int height(int x, int z) {
        return worker(program(NO_FIELD)).column(Math.floorDiv(x + cellWidth / 2, cellWidth) * cellWidth,
                Math.floorDiv(z + cellWidth / 2, cellWidth) * cellWidth);
    }

    /** Height and biome at a terrain cell corner: {@code height << 16 | palette index}. Any thread. */
    public int surface(int x, int z) {
        Worker w = worker(program(NO_FIELD));
        int h = w.column(x, z);
        int y = climateY(h);
        w.climate(y);
        return h << 16 | paletteIndex(w.biome(x, y, z)) & 0xFFFF;
    }

    /** Blocks over the estimated surface a height scan starts at. */
    private static final int HEADROOM = 64;

    /** One thread's column kernel. */
    final class Worker {

        final CpuVm vm;
        private final Slot[] slots = { new Slot(), new Slot(), new Slot(), new Slot(), new Slot(), new Slot() };
        private final Climate.Sampler sampler;
        private final double[] climate = new double[6];

        Worker(VmProgram p) {
            vm = new CpuVm(p);
            sampler = new Climate.Sampler(slots[0], slots[1], slots[2], slots[3], slots[4], slots[5],
                    src.settings().spawnTarget());
        }

        /**
         * {@code NoiseBasedChunkGenerator.iterateNoiseColumn} at a cell corner: top y with density > 0. Scan from
         * {@link #HEADROOM} over the surface the climate's depth tells, higher while there is rock: most of a column is
         * sky. Not seen: rock afloat above that.
         */
        int column(int x, int z) {
            double[] r = vm.r;
            r[0] = x;
            r[1] = 0;
            r[2] = z;
            vm.run(VmProgram.COLUMN);
            int k = vm.p.interpSlots;
            int bottom = Math.floorDiv(minY, cellHeight);
            int cells = Math.floorDiv(height, cellHeight);
            int over = Math.max(1, HEADROOM / cellHeight);
            int top = Math.clamp(estimate() + over, 1, cells);
            corner((bottom + top) * cellHeight, vm.hi);
            while (top < cells && solid((bottom + top) * cellHeight)) {
                top = Math.min(cells, top + over);
                corner((bottom + top) * cellHeight, vm.hi);
            }
            for (int cell = top - 1; cell >= 0; cell--) {
                int y0 = (bottom + cell) * cellHeight;
                r[1] = y0;
                vm.run(VmProgram.CORNER);
                System.arraycopy(vm.out, 0, vm.lo, 0, k);
                for (int dy = cellHeight - 1; dy >= 0; dy--) {
                    r[1] = y0 + dy;
                    vm.t = (double) dy / (double) cellHeight;
                    vm.run(VmProgram.BLOCK);
                    if (vm.out[0] > 0.0) {
                        return y0 + dy;
                    }
                }
                System.arraycopy(vm.lo, 0, vm.hi, 0, k);
            }
            return minY - 1;
        }

        private void corner(int y, double[] into) {
            vm.r[1] = y;
            vm.run(VmProgram.CORNER);
            System.arraycopy(vm.out, 0, into, 0, vm.p.interpSlots);
        }

        /** Rock at the corner last put in {@code vm.hi}. */
        private boolean solid(int y) {
            System.arraycopy(vm.hi, 0, vm.lo, 0, vm.p.interpSlots);
            vm.r[1] = y;
            vm.t = 0;
            vm.run(VmProgram.BLOCK);
            return vm.out[0] > 0.0;
        }

        /** Cells below y where depth is 0, depth being a straight line in y; all of them where it is not one. */
        private int estimate() {
            int all = Math.floorDiv(height, cellHeight);
            int low = minY + height / 4;
            int step = height / 8;
            double a = depth(low);
            double b = depth(low + step);
            double c = depth(low + 2 * step);
            double fall = a - c;
            if (!(fall > 1e-6) || Math.abs(a + c - 2 * b) > 1e-3 * fall) {
                return all;
            }
            double y = low + 2 * step * (a / fall);
            return (int) Math.clamp(Math.floor((y - minY) / cellHeight), 0, all);
        }

        private double depth(int y) {
            vm.r[1] = y;
            vm.run(VmProgram.CLIMATE);
            return vm.out[4];
        }

        double[] climate(int y) {
            vm.r[1] = y;
            vm.run(VmProgram.CLIMATE);
            System.arraycopy(vm.out, 0, climate, 0, 6);
            return climate;
        }

        double field(int y) {
            vm.r[1] = y;
            vm.run(VmProgram.FIELD);
            return vm.out[0];
        }

        Holder<Biome> biome(int x, int y, int z) {
            for (int i = 0; i < 6; i++) {
                slots[i].value = climate[i];
            }
            return src.biomes().getNoiseBiome(x >> 2, y >> 2, z >> 2, sampler);
        }

        Holder<Biome> biome(int x, int y, int z, double t, double h, double c, double e, double d, double w) {
            climate[0] = t;
            climate[1] = h;
            climate[2] = c;
            climate[3] = e;
            climate[4] = d;
            climate[5] = w;
            return biome(x, y, z);
        }
    }

    /** Climate sampler input set per column. */
    private static final class Slot implements DensityFunction.SimpleFunction {

        double value;

        @Override
        public double compute(FunctionContext ctx) {
            return value;
        }

        @Override
        public double minValue() {
            return Double.NEGATIVE_INFINITY;
        }

        @Override
        public double maxValue() {
            return Double.POSITIVE_INFINITY;
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() {
            return KeyDispatchDataCodec.of(MapCodec.unit(this));
        }
    }
}
