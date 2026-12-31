package com.wf.wflib.compat.spacecore;

import com.golem.spacecore.planet.math.CubeFace;
import com.golem.spacecore.planet.math.FaceTopology;
import com.golem.spacecore.planet.world.FaceLayout;
import com.golem.spacecore.planet.world.PlanetGeometry;
import com.golem.spacecore.planet.world.PlanetLevels;
import com.golem.spacecore.planet.world.SeamFrames;
import com.golem.spacecore.planet.world.SeamViews;

import com.google.common.collect.MapMaker;

import com.wf.wflib.core.api.Ground;
import com.wf.wflib.core.api.Turn;

import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Neighbouring faces: rigid unfolding. The far face: a shift onto its great-circle bearing and distance. */
public final class SpaceCoreGround implements Ground {

    /** Steps over edges for one straight line; two get round a cube corner. */
    private static final int HOPS = 4;
    private static final Map<PlanetGeometry, SpaceCoreGround> OF = new MapMaker().weakKeys().weakValues().makeMap();

    private final PlanetGeometry geometry;
    private final SpaceCoreShape shape;

    private SpaceCoreGround(PlanetGeometry geometry) {
        this.geometry = geometry;
        this.shape = SpaceCoreShape.of(geometry);
    }

    static Ground of(Level level) {
        PlanetGeometry g = PlanetLevels.geometry(level);
        return g == null ? FLAT : of(g);
    }

    public static SpaceCoreGround of(PlanetGeometry geometry) {
        return OF.computeIfAbsent(geometry, SpaceCoreGround::new);
    }

    static Turn turn(SeamViews.Planar p) {
        return p.isIdentity() ? Turn.NONE : new Turn(p.r00(), p.r01(), p.r10(), p.r11(), p.tx(), p.tz());
    }

    @Override
    public Turn view(double fromX, double fromZ, double x, double z) {
        SeamViews.Planar p = SeamFrames.toViewer(geometry, fromX, fromZ, x, z, Double.POSITIVE_INFINITY);
        if (p != null) {
            return turn(p);
        }
        double[] a = shape.direction(fromX, fromZ);
        double[] b = shape.direction(x, z);
        double k = dot(a, b);
        double[] way = { b[0] - k * a[0], b[1] - k * a[1], b[2] - k * a[2] };
        double[] east = tangent(fromX, fromZ, 1, 0);
        double[] south = tangent(fromX, fromZ, 0, 1);
        double dx = dot(way, east);
        double dz = dot(way, south);
        double length = Math.hypot(dx, dz);
        double blocks = shape.radius() * Math.acos(Math.clamp(k, -1.0, 1.0));
        double ux = length < 1e-9 ? 1.0 : dx / length;
        double uz = length < 1e-9 ? 0.0 : dz / length;
        return Turn.shift(fromX + ux * blocks - x, fromZ + uz * blocks - z);
    }

    @Override
    public Turn leaving(double fromX, double fromZ, double x, double z) {
        CubeFace face = SeamViews.faceAt(geometry, fromX, fromZ);
        if (face == null) {
            return Turn.NONE;
        }
        FaceLayout layout = geometry.layout();
        int n = layout.faceSize();
        Turn t = Turn.NONE;
        for (int hop = 0; hop < HOPS; hop++) {
            double[] ab = layout.faceCoords(face, t.x(x, z), t.z(x, z));
            double u = 2 * ab[0] / n - 1;
            double v = 2 * ab[1] / n - 1;
            if (Math.abs(u) <= 1 && Math.abs(v) <= 1) {
                break;
            }
            FaceTopology.Side side = Math.abs(u) >= Math.abs(v) ? FaceTopology.Side.beyond(u, 0)
                    : FaceTopology.Side.beyond(0, v);
            SeamViews.Edges edges = SeamViews.edges(geometry);
            t = t.then(turn(edges.map(face, side)));
            face = edges.neighbour(face, side);
        }
        return t;
    }

    @Override
    public double edge(double fromX, double fromZ, double x, double z) {
        CubeFace face = SeamViews.faceAt(geometry, fromX, fromZ);
        if (face == null) {
            return 1.0;
        }
        FaceLayout layout = geometry.layout();
        double[] a = layout.faceCoords(face, fromX, fromZ);
        double[] b = layout.faceCoords(face, x, z);
        int n = layout.faceSize();
        return Math.min(edge(a[0], b[0], n), edge(a[1], b[1], n));
    }

    private static double edge(double a, double b, int n) {
        return b > n && a < b ? Math.max(0.0, (n - a) / (b - a)) : b < 0 && a > b ? Math.max(0.0, a / (a - b)) : 1.0;
    }

    @Override
    public Vec3 travel(double fromX, double y, double fromZ, double dx, double dz) {
        double blocks = Math.hypot(dx, dz);
        if (blocks < 1e-9) {
            return new Vec3(fromX, y, fromZ);
        }
        double[] a = shape.direction(fromX, fromZ);
        double[] east = tangent(fromX, fromZ, 1, 0);
        double[] south = tangent(fromX, fromZ, 0, 1);
        double[] way = new double[3];
        for (int i = 0; i < 3; i++) {
            way[i] = (east[i] * dx + south[i] * dz) / blocks;
        }
        double length = Math.sqrt(dot(way, way));
        double cos = Math.cos(blocks / shape.radius());
        double sin = Math.sin(blocks / shape.radius()) / length;
        double[] to = shape.column(new double[] { a[0] * cos + way[0] * sin, a[1] * cos + way[1] * sin,
                a[2] * cos + way[2] * sin });
        return new Vec3(to[0], y, to[1]);
    }

    /** Reaches one face over. A face keeps its apron: an entity crosses a little past the edge. */
    @Override
    public List<AABB> areas(AABB box) {
        CubeFace face = SeamViews.faceAt(geometry, (box.minX + box.maxX) / 2, (box.minZ + box.maxZ) / 2);
        if (face == null) {
            return List.of(box);
        }
        AABB own = region(face, box);
        AABB inner = own.inflate(-FaceLayout.APRON, 0, -FaceLayout.APRON);
        if (inner.minX <= box.minX && inner.minZ <= box.minZ && box.maxX <= inner.maxX && box.maxZ <= inner.maxZ) {
            return List.of(box);
        }
        List<AABB> out = new ArrayList<>(3);
        out.add(box.intersect(own));
        SeamViews.Edges edges = SeamViews.edges(geometry);
        for (FaceTopology.Side side : FaceTopology.Side.values()) {
            AABB there = turn(edges.map(face, side)).box(box);
            AABB region = region(edges.neighbour(face, side), box);
            if (there.intersects(region)) {
                out.add(there.intersect(region));
            }
        }
        return out;
    }

    @Override
    public List<Turn> within(double x, double z, double reach) {
        CubeFace face = SeamViews.faceAt(geometry, x, z);
        if (face == null) {
            return List.of(Turn.NONE);
        }
        AABB box = new AABB(x - reach, 0, z - reach, x + reach, 1, z + reach);
        List<Turn> out = new ArrayList<>(3);
        out.add(Turn.NONE);
        SeamViews.Edges edges = SeamViews.edges(geometry);
        for (FaceTopology.Side side : FaceTopology.Side.values()) {
            Turn t = turn(edges.map(face, side));
            if (t.box(box).intersects(region(edges.neighbour(face, side), box))) {
                out.add(t);
            }
        }
        return out;
    }

    private AABB region(CubeFace face, AABB heights) {
        FaceLayout layout = geometry.layout();
        int x = layout.originX(face);
        int z = layout.originZ(face);
        int n = layout.faceSize() + FaceLayout.APRON;
        return new AABB(x - FaceLayout.APRON, heights.minY, z - FaceLayout.APRON, x + n, heights.maxY, z + n);
    }

    /** Unit vector along the ground; measured inwards at an edge, where the block outside is no ground. */
    private double[] tangent(double x, double z, int sx, int sz) {
        int step = shape.onFace((int) Math.floor(x + sx), (int) Math.floor(z + sz)) ? 1 : -1;
        double[] a = shape.direction(x, z);
        double[] b = shape.direction(x + step * sx, z + step * sz);
        double[] t = { (b[0] - a[0]) * step, (b[1] - a[1]) * step, (b[2] - a[2]) * step };
        double k = 1 / Math.sqrt(dot(t, t));
        return new double[] { t[0] * k, t[1] * k, t[2] * k };
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }
}
