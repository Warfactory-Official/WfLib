package com.wf.wflib.world.preview;

import com.wf.wflib.world.density.ContinentSkeleton;
import com.wf.wflib.world.preview.DfGraph.Node;
import com.wf.wflib.world.preview.DfGraph.Op;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * {@link DfGraph} -> {@link VmProgram}. Lazy nodes (range/mix/select/spline points, MUL/MIN/MAX over a heavy
 * operand) branch; a node needed unconditionally by a scope and also inside one of its arms is emitted before the
 * arms (else recomputed past the join). Code is forward-only => linear scan over instruction order is exact.
 */
final class VmCompiler {

    private enum Mode { COLUMN, CORNER, BLOCK, POINT }

    private static final int INF = Integer.MAX_VALUE;

    private final DfGraph g;
    private Mode mode = Mode.COLUMN;

    private final IntArrayList words = new IntArrayList();
    private final IntArrayList regAt = new IntArrayList();
    private final IntArrayList regIns = new IntArrayList();
    private final IntArrayList labelAt = new IntArrayList();
    private final IntArrayList labelPc = new IntArrayList();
    private int instructions;
    private int nextVreg = 3;

    private final Int2IntOpenHashMap avail = new Int2IntOpenHashMap();
    private final IntArrayList undo = new IntArrayList();

    private final DoubleArrayList pool = new DoubleArrayList();
    private final Long2IntOpenHashMap scalar = new Long2IntOpenHashMap();
    private final IdentityHashMap<Object, Integer> noiseIdx = new IdentityHashMap<>();
    private final List<NormalNoise> noises = new ArrayList<>();
    private final IdentityHashMap<Object, Integer> blendedIdx = new IdentityHashMap<>();
    private final List<BlendedNoise> blended = new ArrayList<>();
    private final IdentityHashMap<Object, Integer> javaIdx = new IdentityHashMap<>();
    private final List<DensityFunction> java = new ArrayList<>();
    private final IdentityHashMap<Object, Integer> skeletonIdx = new IdentityHashMap<>();
    private final Int2IntOpenHashMap interpSlot = new Int2IntOpenHashMap();
    private final IntArrayList interpNodes = new IntArrayList();

    private VmCompiler(DfGraph g) {
        this.g = g;
        avail.defaultReturnValue(-1);
        scalar.defaultReturnValue(-1);
        interpSlot.defaultReturnValue(-1);
        avail.put(g.bx, 0);
        avail.put(g.by, 1);
        avail.put(g.bz, 2);
    }

    /** {@code climate} = temperature, vegetation, continents, erosion, depth, ridges; {@code field} < 0 => none. */
    static VmProgram compile(DfGraph g, int finalDensity, int[] climate, int field, Map<String, Integer> unsupported) {
        return new VmCompiler(g).run(finalDensity, climate, field, unsupported);
    }

    private VmProgram run(int finalDensity, int[] climate, int field, Map<String, Integer> unsupported) {
        collectInterp(finalDensity);
        int[] cornerRoots = new int[interpNodes.size()];
        for (int i = 0; i < cornerRoots.length; i++) {
            cornerRoots[i] = g.node(interpNodes.getInt(i)).in[0];
        }
        BitSet frontier = new BitSet(g.size());
        frontier(cornerRoots, Mode.CORNER, frontier);
        frontier(new int[] { finalDensity }, Mode.BLOCK, frontier);
        frontier(climate, Mode.POINT, frontier);
        if (field >= 0) {
            frontier(new int[] { field }, Mode.POINT, frontier);
        }

        int[] start = new int[VmProgram.STAGES];
        int[] end = new int[VmProgram.STAGES];
        int[] endIns = new int[VmProgram.STAGES];

        mode = Mode.COLUMN;
        start[VmProgram.COLUMN] = words.size();
        emitScope(frontier.stream().toArray());
        end[VmProgram.COLUMN] = words.size();
        endIns[VmProgram.COLUMN] = instructions;

        stage(VmProgram.CORNER, Mode.CORNER, cornerRoots, start, end);
        stage(VmProgram.BLOCK, Mode.BLOCK, new int[] { finalDensity }, start, end);
        stage(VmProgram.CLIMATE, Mode.POINT, climate, start, end);
        stage(VmProgram.FIELD, Mode.POINT, field >= 0 ? new int[] { field } : new int[0], start, end);

        int regs = allocate(endIns[VmProgram.COLUMN]);
        int[] code = words.toIntArray();
        for (int i = 0; i < labelAt.size(); i++) {
            int at = labelAt.getInt(i);
            int pc = labelPc.getInt(code[at]);
            if (pc < 0) {
                throw new IllegalStateException("unplaced label " + code[at]);
            }
            code[at] = pc;
        }
        return new VmProgram(code, pool.toDoubleArray(), regs, start, end, interpNodes.size(),
                noises.toArray(NormalNoise[]::new), blended.toArray(BlendedNoise[]::new),
                java.toArray(DensityFunction[]::new), field >= 0, g.size(), frontier.cardinality(), instructions,
                unsupported);
    }

    private void stage(int stage, Mode m, int[] roots, int[] start, int[] end) {
        mode = m;
        int mark = undo.size();
        start[stage] = words.size();
        int[] v = emitScope(roots);
        for (int i = 0; i < v.length; i++) {
            begin(Vm.OUT);
            imm(i);
            use(v[i]);
        }
        end[stage] = words.size();
        restore(mark);
    }

    // ---- analysis ----

    private void collectInterp(int root) {
        BitSet seen = new BitSet(g.size());
        IntArrayList stack = IntArrayList.of(root);
        while (!stack.isEmpty()) {
            int id = stack.popInt();
            if (seen.get(id)) {
                continue;
            }
            seen.set(id);
            Node n = g.node(id);
            if (!n.yDep) {
                continue;
            }
            if (n.op == Op.INTERP) {
                interpSlot.put(id, interpNodes.size());
                interpNodes.add(id);
                continue;
            }
            for (int in : n.in) {
                stack.add(in);
            }
        }
    }

    private void frontier(int[] roots, Mode m, BitSet out) {
        BitSet seen = new BitSet(g.size());
        IntArrayList stack = new IntArrayList(roots);
        while (!stack.isEmpty()) {
            int id = stack.popInt();
            if (seen.get(id)) {
                continue;
            }
            seen.set(id);
            Node n = g.node(id);
            if (!n.yDep) {
                if (!n.isConst() && n.op != Op.BX && n.op != Op.BZ) {
                    out.set(id);
                }
                continue;
            }
            if (n.op == Op.INTERP && m == Mode.BLOCK) {
                continue;
            }
            for (int in : n.in) {
                stack.add(in);
            }
        }
    }

    private boolean lazyEdge(Node n, int i) {
        return switch (n.op) {
            case RANGE, MIX, SELECT, SPLINE -> i >= 1;
            case MUL, MIN, MAX -> i == 1 && g.node(n.in[1]).heavy;
            case INTERP -> mode == Mode.BLOCK;
            default -> false;
        };
    }

    private boolean followed(Node n) {
        return !(n.op == Op.INTERP && mode == Mode.BLOCK);
    }

    private BitSet eagerClosure(int[] roots) {
        BitSet out = new BitSet(g.size());
        IntArrayList stack = new IntArrayList(roots);
        while (!stack.isEmpty()) {
            int id = stack.popInt();
            if (out.get(id) || avail.containsKey(id)) {
                continue;
            }
            out.set(id);
            Node n = g.node(id);
            for (int i = 0; i < n.in.length; i++) {
                if (!lazyEdge(n, i)) {
                    stack.add(n.in[i]);
                }
            }
        }
        return out;
    }

    /** Nodes of {@code closure} also reachable through some lazy arm inside it. */
    private BitSet armShared(BitSet closure) {
        IntArrayList stack = new IntArrayList();
        for (int id = closure.nextSetBit(0); id >= 0; id = closure.nextSetBit(id + 1)) {
            Node n = g.node(id);
            if (!followed(n)) {
                continue;
            }
            for (int i = 0; i < n.in.length; i++) {
                if (lazyEdge(n, i)) {
                    stack.add(n.in[i]);
                }
            }
        }
        BitSet reach = new BitSet(g.size());
        while (!stack.isEmpty()) {
            int id = stack.popInt();
            if (reach.get(id) || avail.containsKey(id)) {
                continue;
            }
            reach.set(id);
            Node n = g.node(id);
            if (!followed(n)) {
                continue;
            }
            for (int in : n.in) {
                stack.add(in);
            }
        }
        reach.and(closure);
        return reach;
    }

    // ---- emission ----

    private int[] emitScope(int[] roots) {
        BitSet closure = eagerClosure(roots);
        BitSet shared = armShared(closure);
        // node ids are topological (inputs interned first)
        for (int id = shared.nextSetBit(0); id >= 0; id = shared.nextSetBit(id + 1)) {
            emit(id);
        }
        int[] out = new int[roots.length];
        for (int i = 0; i < roots.length; i++) {
            out[i] = emit(roots[i]);
        }
        return out;
    }

    private int arm(int root) {
        int mark = undo.size();
        int v = emitScope(new int[] { root })[0];
        restore(mark);
        return v;
    }

    private void put(int node, int vreg) {
        if (!avail.containsKey(node)) {
            avail.put(node, vreg);
            undo.add(node);
        }
    }

    private void restore(int mark) {
        while (undo.size() > mark) {
            avail.remove(undo.removeInt(undo.size() - 1));
        }
    }

    private int emit(int id) {
        int have = avail.get(id);
        if (have >= 0) {
            return have;
        }
        Node n = g.node(id);
        int r = switch (n.op) {
            case BX, BY, BZ -> throw new IllegalStateException("coordinate not pinned");
            case CONST -> {
                int d = vreg();
                begin(Vm.CONST);
                def(d);
                imm(scalar(n.value()));
                yield d;
            }
            case INTERP -> {
                if (mode != Mode.BLOCK) {
                    yield emit(n.in[0]);
                }
                int d = vreg();
                begin(Vm.INTERP);
                def(d);
                imm(interpSlot.get(id));
                yield d;
            }
            case RANGE -> range(n);
            case MIX -> mix(n);
            case SELECT -> select(n);
            case SPLINE -> spline(n);
            case MUL, MIN, MAX -> g.node(n.in[1]).heavy ? lazyBinary(n) : eagerBinary(n);
            default -> eager(n);
        };
        put(id, r);
        return r;
    }

    private int eagerBinary(Node n) {
        int a = emit(n.in[0]);
        int b = emit(n.in[1]);
        return binaryOp(n, a, b, vreg());
    }

    private int binaryOp(Node n, int a, int b, int d) {
        switch (n.op) {
            case MUL -> {
                begin(Vm.MUL);
                def(d);
                use(a);
                use(b);
            }
            case MIN, MAX -> {
                begin(n.op == Op.MIN ? Vm.MIN : Vm.MAX);
                def(d);
                use(a);
                use(b);
                imm(scalar(n.k[0]));
            }
            default -> throw new IllegalStateException(n.op.name());
        }
        return d;
    }

    private int lazyBinary(Node n) {
        int a = emit(n.in[0]);
        int d = vreg();
        int skip = label();
        switch (n.op) {
            case MUL -> {
                begin(Vm.JZ_SET);
                def(d);
                use(a);
                target(skip);
            }
            case MIN, MAX -> {
                begin(n.op == Op.MIN ? Vm.JLT_MOV : Vm.JGT_MOV);
                def(d);
                use(a);
                imm(scalar(n.k[0]));
                target(skip);
            }
            default -> throw new IllegalStateException(n.op.name());
        }
        int b = arm(n.in[1]);
        binaryOp(n, a, b, d);
        place(skip);
        return d;
    }

    private int range(Node n) {
        int in = emit(n.in[0]);
        int d = vreg();
        int out = label();
        int done = label();
        begin(Vm.JNR);
        use(in);
        imm(pair(n.k[0], n.k[1]));
        target(out);
        mov(d, arm(n.in[1]));
        jump(done);
        place(out);
        mov(d, arm(n.in[2]));
        place(done);
        return d;
    }

    private int mix(Node n) {
        int in = emit(n.in[0]);
        int d = vreg();
        int notLow = label();
        int between = label();
        int done = label();
        begin(Vm.JNLE);
        use(in);
        imm(scalar(0.0));
        target(notLow);
        mov(d, arm(n.in[1]));
        jump(done);
        place(notLow);
        begin(Vm.JNGE);
        use(in);
        imm(scalar(1.0));
        target(between);
        mov(d, arm(n.in[2]));
        jump(done);
        place(between);
        int mark = undo.size();
        int[] ab = emitScope(new int[] { n.in[1], n.in[2] });
        restore(mark);
        begin(Vm.MIXLERP);
        def(d);
        use(in);
        use(ab[0]);
        use(ab[1]);
        place(done);
        return d;
    }

    private int select(Node n) {
        int in = emit(n.in[0]);
        int d = vreg();
        int done = label();
        for (int i = 0; i + 2 < n.in.length; i++) {
            int next = label();
            begin(Vm.JNIR);
            use(in);
            imm(pair(n.k[2 * i], n.k[2 * i + 1]));
            target(next);
            mov(d, arm(n.in[i + 2]));
            jump(done);
            place(next);
        }
        mov(d, arm(n.in[1]));
        place(done);
        return d;
    }

    private int spline(Node n) {
        int count = n.in.length - 1;
        int coord = emit(n.in[0]);
        int table = pool.size();
        pool.add(count);
        for (double v : n.k) {
            pool.add(v);
        }
        boolean leaf = true;
        for (int i = 0; i < count; i++) {
            Node p = g.node(n.in[i + 1]);
            pool.add(p.isConst() ? p.value() : 0.0);
            leaf &= p.isConst();
        }
        int d = vreg();
        if (leaf) {
            begin(Vm.SPLINE_LEAF);
            def(d);
            use(coord);
            imm(table);
            return d;
        }
        int idx = vreg();
        begin(Vm.SPLINE_SEG);
        def(idx);
        use(coord);
        imm(table);
        int[] points = new int[count];
        for (int i = 0; i < count; i++) {
            if (g.node(n.in[i + 1]).isConst()) {
                points[i] = -1;
                continue;
            }
            int skip = label();
            begin(Vm.SKIP_UNLESS);
            use(idx);
            imm(count);
            imm(i);
            target(skip);
            int pr = vreg();
            mov(pr, arm(n.in[i + 1]));
            place(skip);
            points[i] = pr;
        }
        begin(Vm.SPLINE_MIX);
        def(d);
        use(coord);
        use(idx);
        imm(table);
        imm(count);
        for (int p : points) {
            if (p < 0) {
                imm(-1);
            } else {
                use(p);
            }
        }
        return d;
    }

    private int eager(Node n) {
        int[] in = new int[n.in.length];
        for (int i = 0; i < in.length; i++) {
            in[i] = emit(n.in[i]);
        }
        int d = vreg();
        switch (n.op) {
            case ADD -> {
                begin(Vm.ADD);
                def(d);
                use(in[0]);
                use(in[1]);
            }
            case ADDK, MULK, CLAMP -> {
                begin(n.op == Op.ADDK ? Vm.ADDK : n.op == Op.MULK ? Vm.MULK : Vm.CLAMP);
                def(d);
                use(in[0]);
                imm(n.op == Op.CLAMP ? pair(n.k[0], n.k[1]) : scalar(n.k[0]));
            }
            case ABS, SQUARE, CUBE, HALF_NEG, QUARTER_NEG, SQUEEZE, SQRT_S, FLOOR, CEIL, SIN, COS, SNAP4, TRUNC -> {
                begin(unaryCode(n.op));
                def(d);
                use(in[0]);
            }
            case YGRAD -> {
                begin(Vm.YGRAD);
                def(d);
                use(in[0]);
                imm(table(n.k));
            }
            case NOISE -> {
                begin(Vm.NOISE);
                def(d);
                use(in[0]);
                use(in[1]);
                use(in[2]);
                imm(ref(noiseIdx, noises, (NormalNoise) n.ref));
                imm(table(n.k));
            }
            case SHIFTED -> {
                begin(Vm.SHIFTED);
                def(d);
                for (int i = 0; i < 6; i++) {
                    use(in[i]);
                }
                imm(ref(noiseIdx, noises, (NormalNoise) n.ref));
                imm(table(n.k));
            }
            case SHIFT3 -> {
                begin(Vm.SHIFT3);
                def(d);
                use(in[0]);
                use(in[1]);
                use(in[2]);
                imm(ref(noiseIdx, noises, (NormalNoise) n.ref));
            }
            case WEIRD -> {
                begin(Vm.WEIRD);
                def(d);
                for (int i = 0; i < 4; i++) {
                    use(in[i]);
                }
                imm(ref(noiseIdx, noises, (NormalNoise) n.ref));
                imm((int) n.k[0]);
            }
            case BLENDED -> {
                begin(Vm.BLENDED);
                def(d);
                use(in[0]);
                use(in[1]);
                use(in[2]);
                imm(ref(blendedIdx, blended, (BlendedNoise) n.ref));
            }
            case SKELETON -> {
                begin(Vm.SKELETON);
                def(d);
                use(in[0]);
                use(in[1]);
                imm(skeleton((ContinentSkeleton) n.ref));
            }
            case DISTANCE -> {
                begin(Vm.DISTANCE);
                def(d);
                use(in[0]);
                use(in[1]);
                imm(table(n.k));
            }
            case JAVA -> {
                begin(Vm.JAVA);
                def(d);
                use(in[0]);
                use(in[1]);
                use(in[2]);
                imm(ref(javaIdx, java, (DensityFunction) n.ref));
            }
            default -> throw new IllegalStateException("no eager form for " + n.op);
        }
        return d;
    }

    private static int unaryCode(Op op) {
        return switch (op) {
            case ABS -> Vm.ABS;
            case SQUARE -> Vm.SQUARE;
            case CUBE -> Vm.CUBE;
            case HALF_NEG -> Vm.HALF_NEG;
            case QUARTER_NEG -> Vm.QUARTER_NEG;
            case SQUEEZE -> Vm.SQUEEZE;
            case SQRT_S -> Vm.SQRT_S;
            case FLOOR -> Vm.FLOOR;
            case CEIL -> Vm.CEIL;
            case SIN -> Vm.SIN;
            case COS -> Vm.COS;
            case SNAP4 -> Vm.SNAP4;
            case TRUNC -> Vm.TRUNC;
            default -> throw new IllegalArgumentException(op.name());
        };
    }

    private void mov(int d, int a) {
        begin(Vm.MOV);
        def(d);
        use(a);
    }

    private void jump(int label) {
        begin(Vm.JMP);
        target(label);
    }

    // ---- pool / refs ----

    private int scalar(double v) {
        long bits = Double.doubleToRawLongBits(v);
        int at = scalar.get(bits);
        if (at < 0) {
            at = pool.size();
            pool.add(v);
            scalar.put(bits, at);
        }
        return at;
    }

    private int pair(double a, double b) {
        int at = pool.size();
        pool.add(a);
        pool.add(b);
        return at;
    }

    private int table(double[] k) {
        int at = pool.size();
        for (double v : k) {
            pool.add(v);
        }
        return at;
    }

    /** {@code n, then per continent: solids, bites, scale, cull, far, bound(x,z,r), discs(x,z,r)...}. */
    private int skeleton(ContinentSkeleton s) {
        Integer have = skeletonIdx.get(s);
        if (have != null) {
            return have;
        }
        int at = pool.size();
        pool.add(s.continents().size());
        for (var c : s.continents()) {
            pool.add(c.solids().size());
            pool.add(c.bites().size());
            pool.add(c.scale());
            pool.add(c.cull());
            pool.add(c.far());
            disc(c.bound());
            c.solids().forEach(this::disc);
            c.bites().forEach(this::disc);
        }
        skeletonIdx.put(s, at);
        return at;
    }

    private void disc(ContinentSkeleton.Disc d) {
        pool.add(d.x());
        pool.add(d.z());
        pool.add(d.r());
    }

    private static <T> int ref(IdentityHashMap<Object, Integer> index, List<T> list, T value) {
        Integer have = index.get(value);
        if (have != null) {
            return have;
        }
        index.put(value, list.size());
        list.add(value);
        return list.size() - 1;
    }

    // ---- code buffer ----

    private int vreg() {
        return nextVreg++;
    }

    private void begin(int op) {
        words.add(op);
        instructions++;
    }

    private void def(int vreg) {
        use(vreg);
    }

    private void use(int vreg) {
        words.add(vreg);
        regAt.add(words.size() - 1);
        regIns.add(instructions - 1);
    }

    private void imm(int v) {
        words.add(v);
    }

    private int label() {
        labelPc.add(-1);
        return labelPc.size() - 1;
    }

    private void target(int label) {
        words.add(label);
        labelAt.add(words.size() - 1);
    }

    private void place(int label) {
        labelPc.set(label, words.size());
    }

    /** Linear scan; column values read past the column stage live to the end (every per-y stage reads them). */
    private int allocate(int columnEnd) {
        int[] first = new int[nextVreg];
        int[] last = new int[nextVreg];
        Arrays.fill(first, INF);
        Arrays.fill(last, -1);
        for (int i = 0; i < regAt.size(); i++) {
            int v = words.getInt(regAt.getInt(i));
            int at = regIns.getInt(i);
            first[v] = Math.min(first[v], at);
            last[v] = Math.max(last[v], at);
        }
        for (int v = 3; v < nextVreg; v++) {
            if (first[v] < columnEnd && last[v] >= columnEnd) {
                last[v] = INF;
            }
        }
        Integer[] order = new Integer[nextVreg - 3];
        for (int v = 3; v < nextVreg; v++) {
            order[v - 3] = v;
        }
        Arrays.sort(order, (a, b) -> Integer.compare(first[a], first[b]));
        int[] phys = new int[nextVreg];
        phys[0] = 0;
        phys[1] = 1;
        phys[2] = 2;
        PriorityQueue<Integer> free = new PriorityQueue<>();
        PriorityQueue<Integer> active = new PriorityQueue<>((a, b) -> Integer.compare(last[a], last[b]));
        int top = 3;
        for (int v : order) {
            if (first[v] == INF) {
                continue;
            }
            while (!active.isEmpty() && last[active.peek()] < first[v]) {
                free.add(phys[active.poll()]);
            }
            phys[v] = free.isEmpty() ? top++ : free.poll();
            active.add(v);
        }
        for (int i = 0; i < regAt.size(); i++) {
            int at = regAt.getInt(i);
            words.set(at, phys[words.getInt(at)]);
        }
        return top;
    }
}
