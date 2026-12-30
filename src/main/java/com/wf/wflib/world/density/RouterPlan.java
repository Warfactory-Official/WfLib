package com.wf.wflib.world.density;

import com.google.common.collect.MapMaker;

import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseRouter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A router's graph with every node once. {@code NoiseChunk} maps the router for each chunk with {@code mapAll}, which
 * walks it as a tree, and finds equal nodes by hashing what is under them: lithosphere's 800 nodes stand in hundreds of
 * places => a quarter second a chunk. Walked and compared once a world here; a chunk maps each node once, in the same
 * order, and shares what it shared.
 *
 * <p>A node is kept as its own {@code mapAll} made it, its inputs replaced by {@link Ref}: any class of function will do.
 */
public final class RouterPlan {

    /** Weak keys compare by identity: a router's own hash is the slow one. */
    private static final Map<NoiseRouter, RouterPlan> PLANS = new MapMaker().weakKeys().makeMap();

    /** Inputs before what uses them. */
    private final List<DensityFunction> nodes;
    private final NoiseRouter router;
    private final DensityFunction cell;

    private RouterPlan(NoiseRouter of) {
        Walk walk = new Walk();
        router = of.mapAll(walk);
        cell = DensityFunctions.cacheAllInCell(DensityFunctions.add(of.finalDensity(),
                DensityFunctions.BeardifierMarker.INSTANCE)).mapAll(walk);
        nodes = List.copyOf(walk.nodes);
    }

    public static RouterPlan of(NoiseRouter router) {
        return PLANS.computeIfAbsent(router, RouterPlan::new);
    }

    /** One chunk's functions. {@code cell} = {@code cacheAllInCell(finalDensity + beardifier)}, what blocks are asked of. */
    public record Wired(NoiseRouter router, DensityFunction cell) {}

    /** {@code wrap} = {@code NoiseChunk.wrapNew}: a node on its own, its inputs wrapped. */
    public Wired wire(DensityFunction.Visitor wrap) {
        Wiring w = new Wiring(wrap, new DensityFunction[nodes.size()]);
        for (int i = 0; i < w.made.length; i++) {
            w.made[i] = nodes.get(i).mapAll(w);
        }
        return new Wired(router.mapAll(w), cell.mapAll(w));
    }

    int size() {
        return nodes.size();
    }

    /** Stands for node {@code id}. Equal ids = equal functions. */
    private record Ref(int id, double minValue, double maxValue) implements DensityFunction {

        @Override
        public DensityFunction mapAll(Visitor visitor) {
            return visitor instanceof Wiring w ? w.made[id] : this;
        }

        @Override
        public double compute(FunctionContext ctx) {
            throw new UnsupportedOperationException("a plan is no function");
        }

        @Override
        public void fillArray(double[] values, ContextProvider provider) {
            throw new UnsupportedOperationException("a plan is no function");
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() {
            throw new UnsupportedOperationException("a plan is no function");
        }
    }

    private static final class Walk implements DensityFunction.Visitor {

        private final List<DensityFunction> nodes = new ArrayList<>();
        private final Map<DensityFunction, DensityFunction> refs = new HashMap<>();

        @Override
        public DensityFunction apply(DensityFunction f) {
            // As NoiseChunk has it. Constants stay: sums and products with one are made as other classes.
            if (f instanceof DensityFunctions.HolderHolder h) {
                return h.function().value();
            }
            if (f instanceof DensityFunctions.Constant) {
                return f;
            }
            return refs.computeIfAbsent(f, n -> {
                nodes.add(n);
                return new Ref(nodes.size() - 1, n.minValue(), n.maxValue());
            });
        }
    }

    private record Wiring(DensityFunction.Visitor wrap, DensityFunction[] made) implements DensityFunction.Visitor {

        @Override
        public DensityFunction apply(DensityFunction f) {
            return wrap.apply(f);
        }

        @Override
        public DensityFunction.NoiseHolder visitNoise(DensityFunction.NoiseHolder noise) {
            return wrap.visitNoise(noise);
        }
    }
}
