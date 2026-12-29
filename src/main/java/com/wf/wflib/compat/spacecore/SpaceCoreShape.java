package com.wf.wflib.compat.spacecore;

import com.golem.spacecore.planet.math.CubeFace;
import com.golem.spacecore.planet.math.CubeSphere;
import com.golem.spacecore.planet.math.FaceTopology;
import com.golem.spacecore.planet.math.Vec3;
import com.golem.spacecore.planet.world.FaceLayout;
import com.golem.spacecore.planet.world.PlanetGeometry;
import com.golem.spacecore.planet.world.PlanetSettings;
import com.golem.spacecore.planet.world.gen.CubePlanetChunkGenerator;
import com.golem.spacecore.planet.world.gen.SphereRemap;

import com.google.common.collect.MapMaker;

import com.wf.wflib.world.api.PlanetShape;
import com.wf.wflib.world.api.PlanetShapes;

import net.minecraft.core.Holder;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;

import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Space Core's cube-sphere as wflib's world code sees it. */
public final class SpaceCoreShape implements PlanetShape {

    /** The face round the origin first, then as {@link FaceLayout} has them. */
    private static final CubeFace[] ORDER = { CubeFace.POS_Y, CubeFace.POS_X, CubeFace.POS_Z, CubeFace.NEG_X,
            CubeFace.NEG_Z, CubeFace.NEG_Y };
    /** Land goes on over cube edges: gravel, soil depth, no caves cut there. */
    static final int LAND_RULES = 2;

    private static final Map<PlanetGeometry, SpaceCoreShape> OF = new MapMaker().weakKeys().weakValues().makeMap();

    private static final Map<Integer, SpaceCoreShape> BY_FACE = new ConcurrentHashMap<>();

    public static final PlanetShapes.Provider PROVIDER = new PlanetShapes.Provider() {
        @Override
        @Nullable
        public PlanetShape of(ChunkGenerator generator) {
            return generator instanceof CubePlanetChunkGenerator g ? SpaceCoreShape.of(g.geometry()) : null;
        }

        @Override
        public PlanetShape forFace(int faceSize) {
            return BY_FACE.computeIfAbsent(faceSize, n -> new SpaceCoreShape(new PlanetGeometry(PlanetSettings.forFace(n))));
        }

        @Override
        public Holder<NoiseGeneratorSettings> settings(NoiseBasedChunkGenerator generator) {
            return generator instanceof CubePlanetChunkGenerator g ? g.originalSettings() : generator.generatorSettings();
        }

        @Override
        public ChunkGenerator resized(ChunkGenerator generator, int faceSize) {
            return ((CubePlanetChunkGenerator) generator).withPlanet(PlanetSettings.forFace(faceSize));
        }

        @Override
        public void refresh(ChunkGenerator generator) {
            if (generator instanceof WarfactoryPlanetGenerator g) {
                g.refresh();
            }
        }
    };

    private final PlanetGeometry geometry;
    private final int[] bounds;

    public SpaceCoreShape(PlanetGeometry geometry) {
        this.geometry = geometry;
        FaceLayout l = geometry.layout();
        int[] b = { Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE };
        for (CubeFace f : ORDER) {
            b[0] = Math.min(b[0], l.originX(f));
            b[1] = Math.min(b[1], l.originZ(f));
            b[2] = Math.max(b[2], l.originX(f) + l.faceSize());
            b[3] = Math.max(b[3], l.originZ(f) + l.faceSize());
        }
        this.bounds = b;
    }

    PlanetGeometry geometry() {
        return geometry;
    }

    static SpaceCoreShape of(PlanetGeometry geometry) {
        return OF.computeIfAbsent(geometry, SpaceCoreShape::new);
    }

    @Override
    public int faceSize() {
        return geometry.layout().faceSize();
    }

    @Override
    public double radius() {
        return geometry.radius();
    }

    @Override
    public double[] direction(int x, int z) {
        return geometry.direction(x, z);
    }

    @Override
    public double[] direction(double x, double z) {
        FaceLayout l = geometry.layout();
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        if (!l.onFace(bx, bz)) {
            return geometry.direction(bx, bz);
        }
        CubeFace f = l.regionOf(bx, bz);
        double[] ab = l.faceCoords(f, x, z);
        int n = l.faceSize();
        Vec3 d = geometry.sphere().toSphere(f, 2 * ab[0] / n - 1, 2 * ab[1] / n - 1);
        return new double[] { d.x(), d.y(), d.z() };
    }

    @Override
    public double[] column(double[] d) {
        FaceLayout l = geometry.layout();
        int n = l.faceSize();
        CubeSphere.FacePoint p = geometry.sphere().fromSphere(new Vec3(d[0], d[1], d[2]));
        // A hair inside: the far edge's own coordinate is the first past the face.
        double a = Math.clamp(CubeSphere.faceToBlock(p.u(), n), 1e-3, n - 1e-3);
        double b = Math.clamp(CubeSphere.faceToBlock(p.v(), n), 1e-3, n - 1e-3);
        return l.world(p.face(), a, b);
    }

    @Override
    public double @Nullable [] real(double x, double z) {
        FaceLayout l = geometry.layout();
        CubeFace f = l.regionOf((int) Math.floor(x), (int) Math.floor(z));
        if (f == null) {
            return null;
        }
        int n = l.faceSize();
        double[] ab = l.faceCoords(f, x, z);
        double u = 2 * ab[0] / n - 1, v = 2 * ab[1] / n - 1;
        if (Math.abs(u) <= 1 && Math.abs(v) <= 1) {
            return new double[] { x, z };
        }
        if (Math.abs(u) > 1 && Math.abs(v) > 1) {
            return null;
        }
        FaceTopology.EdgeTransform edge = FaceTopology.edge(f, FaceTopology.Side.beyond(u, v));
        double[] p = edge.mapPoint(u, v);
        return l.world(edge.to(), CubeSphere.faceToBlock(p[0], n), CubeSphere.faceToBlock(p[1], n));
    }

    @Override
    public boolean onFace(int x, int z) {
        return geometry.layout().onFace(x, z);
    }

    @Override
    public boolean allowsStructure(int chunkX, int chunkZ) {
        double core = geometry.settings().coreRadius() * Math.min(faceSize(), CubePlanetChunkGenerator.LARGEST_CORE) / 2;
        return geometry.layout().allowsStructureStart(chunkX, chunkZ, CubePlanetChunkGenerator.EDGE_EXCLUSION, core);
    }

    @Override
    public int[] bounds() {
        return bounds.clone();
    }

    @Override
    public int[] faceOrigin(int face) {
        return new int[] { geometry.layout().originX(ORDER[face]), geometry.layout().originZ(ORDER[face]) };
    }

    @Override
    public DensityFunction onSphere(DensityFunction function) {
        return function.mapAll(new SphereRemap(geometry, null, LAND_RULES));
    }
}
