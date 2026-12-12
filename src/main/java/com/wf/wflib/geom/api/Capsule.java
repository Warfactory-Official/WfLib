package com.wf.wflib.geom.api;

/**
 * Upright rider solid, axis = +y of the caller's frame: flat foot disc (radius r) at {@code cy - hy}, vertical side,
 * crown = upper half-ellipsoid, radii (r, k, r), peaking at {@code cy + hy}. k = 0 => flat cylinder.
 * <p>
 * Oriented-box queries: GJK distance (lower bound), Newton time of impact, support-function pushes.
 * Not thread-safe: holds simplex scratch; one instance per thread or owner.
 */
public final class Capsule {

    /** Distance at or below which body and box count as touching. */
    public static final double TOUCH = 1.0E-7;
    /** Candidate normal shorter than this (parallel pair) dropped. */
    private static final double AXIS_EPS = 1.0E-6;
    private static final int GJK_ITERATIONS = 64;
    /** GJK stop: |v|^2 - v.w <= this * |v|^2. */
    private static final double GJK_REL = 1.0E-12;
    private static final int TOI_ITERATIONS = 32;

    public double cx, cy, cz, r, hy, k;

    private final double[] simplex = new double[12];
    private int points;
    private final double[] v = new double[3];
    private final double[] w = new double[3];
    private final double[] support = new double[3];
    private final double[] normal = new double[3];
    private final double[] candidates = new double[3 * 26];

    public Capsule set(double cx, double cy, double cz, double r, double hy, double k) {
        this.cx = cx;
        this.cy = cy;
        this.cz = cz;
        this.r = r;
        this.hy = hy;
        this.k = k;
        return this;
    }

    /** Body crown: hemisphere, flattened when the solid is shorter than its width. */
    public static double crown(double r, double hy) {
        return Math.min(r, hy);
    }

    /** Horizontal radius at height y in [foot, top]. */
    public static double radiusAt(double cy, double r, double hy, double k, double y) {
        double base = cy + hy - k;
        if (y <= base) {
            return r;
        }
        double u = (y - base) / k;
        return u >= 1 ? 0 : r * Math.sqrt(1 - u * u);
    }

    /** Crown surface height at horizontal distance d < r from the axis. */
    public static double crownAt(double cy, double r, double hy, double k, double d) {
        double u = d / r;
        return cy + hy - k + k * Math.sqrt(Math.max(0, 1 - u * u));
    }

    /** Oriented box: centre, half extents, unit axes u0..u2 (3 doubles each). */
    public static final class Box {
        public double cx, cy, cz, e0, e1, e2;
        public final double[] u = new double[9];

        /** Axes from a unit quaternion. */
        public Box set(double cx, double cy, double cz, double e0, double e1, double e2,
                       double qx, double qy, double qz, double qw) {
            this.cx = cx;
            this.cy = cy;
            this.cz = cz;
            this.e0 = e0;
            this.e1 = e1;
            this.e2 = e2;
            u[0] = 1 - 2 * (qy * qy + qz * qz); u[1] = 2 * (qx * qy + qw * qz); u[2] = 2 * (qx * qz - qw * qy);
            u[3] = 2 * (qx * qy - qw * qz); u[4] = 1 - 2 * (qx * qx + qz * qz); u[5] = 2 * (qy * qz + qw * qx);
            u[6] = 2 * (qx * qz + qw * qy); u[7] = 2 * (qy * qz - qw * qx); u[8] = 1 - 2 * (qx * qx + qy * qy);
            return this;
        }

        public Box set(OBB obb) {
            return set(obb.centerX(), obb.centerY(), obb.centerZ(),
                    obb.extents().x, obb.extents().y, obb.extents().z,
                    obb.rotation().x, obb.rotation().y, obb.rotation().z, obb.rotation().w);
        }

        /** max over box of p.n. */
        double reach(double nx, double ny, double nz) {
            return cx * nx + cy * ny + cz * nz
                    + e0 * Math.abs(u[0] * nx + u[1] * ny + u[2] * nz)
                    + e1 * Math.abs(u[3] * nx + u[4] * ny + u[5] * nz)
                    + e2 * Math.abs(u[6] * nx + u[7] * ny + u[8] * nz);
        }

        void support(double dx, double dy, double dz, double[] out) {
            double s0 = Math.copySign(e0, u[0] * dx + u[1] * dy + u[2] * dz);
            double s1 = Math.copySign(e1, u[3] * dx + u[4] * dy + u[5] * dz);
            double s2 = Math.copySign(e2, u[6] * dx + u[7] * dy + u[8] * dz);
            out[0] = cx + s0 * u[0] + s1 * u[3] + s2 * u[6];
            out[1] = cy + s0 * u[1] + s1 * u[4] + s2 * u[7];
            out[2] = cz + s0 * u[2] + s1 * u[5] + s2 * u[8];
        }

        /** Closest box point to (px, py, pz). */
        void closest(double px, double py, double pz, double[] out) {
            double dx = px - cx, dy = py - cy, dz = pz - cz;
            double s0 = clamp(dx * u[0] + dy * u[1] + dz * u[2], e0);
            double s1 = clamp(dx * u[3] + dy * u[4] + dz * u[5], e1);
            double s2 = clamp(dx * u[6] + dy * u[7] + dz * u[8], e2);
            out[0] = cx + s0 * u[0] + s1 * u[3] + s2 * u[6];
            out[1] = cy + s0 * u[1] + s1 * u[4] + s2 * u[7];
            out[2] = cz + s0 * u[2] + s1 * u[5] + s2 * u[8];
        }

        private static double clamp(double s, double e) {
            return s < -e ? -e : Math.min(s, e);
        }
    }

    /** Body point furthest along d, offset by (ox, oy, oz). */
    private void bodySupport(double dx, double dy, double dz, double ox, double oy, double oz, double[] out) {
        double px = cx + ox, pz = cz + oz;
        double h = Math.sqrt(dx * dx + dz * dz);
        double fx = px, fy = cy + oy - hy, fz = pz;
        if (h > 0) {
            fx += r * dx / h;
            fz += r * dz / h;
        }
        double ex = px, ey = cy + oy + hy - k, ez = pz;
        double q = Math.sqrt(r * r * h * h + k * k * dy * dy);
        if (q > 0) {
            ex += r * r * dx / q;
            ey += k * k * dy / q;
            ez += r * r * dz / q;
        }
        if (fx * dx + fy * dy + fz * dz > ex * dx + ey * dy + ez * dz) {
            out[0] = fx;
            out[1] = fy;
            out[2] = fz;
        } else {
            out[0] = ex;
            out[1] = ey;
            out[2] = ez;
        }
    }

    /** max over body of p.n. */
    private double bodyReach(double nx, double ny, double nz) {
        bodySupport(nx, ny, nz, 0, 0, 0, support);
        return support[0] * nx + support[1] * ny + support[2] * nz;
    }

    /** Unit normal (box -> body) of the last {@link #entry} contact or {@link #separation} plane. */
    public double[] normal() {
        return normal;
    }

    /** Separation along {@link #normal}: lower bound on the distance, 0 = overlapping. */
    public double separation(Box box) {
        return distance(box, 0, 0, 0);
    }

    public boolean overlaps(Box box) {
        return distance(box, 0, 0, 0) < TOUCH;
    }

    /**
     * GJK on (body + offset) - box.
     * @return separation along {@link #normal} (unit, box -> body): a lower bound on the distance; 0 = overlapping.
     *         Normal and separation come from one plane: a Newton step on a mixed pair can overshoot contact.
     */
    private double distance(Box box, double ox, double oy, double oz) {
        // Seed: centre difference.
        v[0] = cx + ox - box.cx;
        v[1] = cy + oy - box.cy;
        v[2] = cz + oz - box.cz;
        if (v[0] == 0 && v[1] == 0 && v[2] == 0) {
            v[1] = 1;
        }
        points = 0;
        double lower = 0;
        for (int it = 0; it < GJK_ITERATIONS; it++) {
            bodySupport(-v[0], -v[1], -v[2], ox, oy, oz, w);
            box.support(v[0], v[1], v[2], support);
            w[0] -= support[0];
            w[1] -= support[1];
            w[2] -= support[2];
            double vv = v[0] * v[0] + v[1] * v[1] + v[2] * v[2];
            double vw = v[0] * w[0] + v[1] * w[1] + v[2] * w[2];
            if (vw > 0 && vw * vw > lower * lower * vv) {
                double length = Math.sqrt(vv);
                lower = vw / length;
                normal[0] = v[0] / length;
                normal[1] = v[1] / length;
                normal[2] = v[2] / length;
            }
            if (points > 0 && vv - vw <= GJK_REL * vv) {
                break;
            }
            System.arraycopy(w, 0, simplex, points * 3, 3);
            points++;
            if (!closestOnSimplex()) {
                return 0;
            }
            if (v[0] * v[0] + v[1] * v[1] + v[2] * v[2] < TOUCH * TOUCH) {
                return 0;
            }
        }
        return lower;
    }

    /**
     * Fraction of the move (mx, my, mz) the body travels before touching box: 0 = touching or overlapping now,
     * 1 = never met. Conservative: never past contact.
     */
    public double entry(Box box, double mx, double my, double mz) {
        double t = 0;
        for (int it = 0; it < TOI_ITERATIONS; it++) {
            double gap = distance(box, t * mx, t * my, t * mz);
            if (gap < TOUCH) {
                return t;
            }
            // d(distance)/dt; convex in t => a non-closing slope never closes later.
            double slope = mx * normal[0] + my * normal[1] + mz * normal[2];
            if (slope >= 0) {
                return 1;
            }
            t -= gap / slope;
            if (t >= 1) {
                return 1;
            }
        }
        return t;
    }

    /**
     * Shallowest separating translation over candidate normals (box faces, frame axes, y x box axes, radial off
     * the box's closest points); up wins ties. Upper bound on the true MTV; always separates along its normal.
     * Call only when {@link #overlaps}.
     * @param mayDescend false => downward push replaced by its horizontal part, lengthened to the same separation
     * @param out push {x, y, z}, then the shallowest candidate depth
     * @return push cost (length along permitted normal); +inf when none permitted
     */
    public double push(Box box, boolean mayDescend, double epsilon, double[] out) {
        int n = candidates(box);
        double best = Double.POSITIVE_INFINITY;
        double bestUp = Double.NEGATIVE_INFINITY;
        double shallowest = Double.POSITIVE_INFINITY;
        for (int i = 0; i < n; i++) {
            double nx = candidates[i * 3], ny = candidates[i * 3 + 1], nz = candidates[i * 3 + 2];
            for (int sign = -1; sign <= 1; sign += 2) {
                nx = -nx;
                ny = -ny;
                nz = -nz;
                double depth = box.reach(nx, ny, nz) + bodyReach(-nx, -ny, -nz);
                shallowest = Math.min(shallowest, depth);
                double cost = depth;
                double scale = depth + epsilon;
                double px = nx, py = ny, pz = nz;
                if (ny < -AXIS_EPS && !mayDescend) {
                    double horizontal = nx * nx + nz * nz;
                    if (horizontal < AXIS_EPS) {
                        continue;
                    }
                    cost = depth / Math.sqrt(horizontal);
                    scale /= horizontal;
                    py = 0;
                }
                if (cost < best - epsilon || cost <= best + epsilon && py > bestUp) {
                    best = cost;
                    bestUp = py;
                    out[0] = px * scale;
                    out[1] = py * scale;
                    out[2] = pz * scale;
                }
            }
        }
        out[3] = shallowest;
        return best;
    }

    private int candidates(Box box) {
        double[] c = candidates;
        int n = 0;
        // Box faces.
        for (int a = 0; a < 3; a++) {
            n = put(c, n, box.u[a * 3], box.u[a * 3 + 1], box.u[a * 3 + 2]);
        }
        // Frame axes: foot, top, side.
        n = put(c, n, 1, 0, 0);
        n = put(c, n, 0, 1, 0);
        n = put(c, n, 0, 0, 1);
        // Side vs box edge: y x u.
        for (int a = 0; a < 3; a++) {
            n = put(c, n, box.u[a * 3 + 2], 0, -box.u[a * 3]);
        }
        // Radial: side off the box point nearest the centre; foot rim and crown off theirs.
        double foot = cy - hy, base = cy + hy - k;
        n = radial(box, n, cx, cy, cz, true);
        n = radial(box, n, cx, foot, cz, false);
        n = radial(box, n, cx, base, cz, false);
        n = radial(box, n, cx, base, cz, true);
        return n;
    }

    private int radial(Box box, int n, double px, double py, double pz, boolean horizontal) {
        box.closest(px, py, pz, support);
        return put(candidates, n, px - support[0], horizontal ? 0 : py - support[1], pz - support[2]);
    }

    private static int put(double[] c, int n, double x, double y, double z) {
        double length = Math.sqrt(x * x + y * y + z * z);
        if (length < AXIS_EPS) {
            return n;
        }
        c[n * 3] = x / length;
        c[n * 3 + 1] = y / length;
        c[n * 3 + 2] = z / length;
        return n + 1;
    }

    // ---------------------------------------------------------------- simplex (Ericson, origin as query point)

    /** Closest simplex point to the origin into v; simplex reduced to its support set. False: origin enclosed. */
    private boolean closestOnSimplex() {
        double[] s = simplex;
        switch (points) {
            case 1 -> {
                v[0] = s[0];
                v[1] = s[1];
                v[2] = s[2];
            }
            case 2 -> segment(0, 1);
            case 3 -> triangle(0, 1, 2, true);
            default -> {
                return tetrahedron();
            }
        }
        return true;
    }

    private void segment(int a, int b) {
        double[] s = simplex;
        int ia = a * 3, ib = b * 3;
        double ex = s[ib] - s[ia], ey = s[ib + 1] - s[ia + 1], ez = s[ib + 2] - s[ia + 2];
        double t = -(s[ia] * ex + s[ia + 1] * ey + s[ia + 2] * ez);
        double ee = ex * ex + ey * ey + ez * ez;
        if (t <= 0) {
            keep(a);
            return;
        }
        if (t >= ee) {
            keep(b);
            return;
        }
        t /= ee;
        v[0] = s[ia] + t * ex;
        v[1] = s[ia + 1] + t * ey;
        v[2] = s[ia + 2] + t * ez;
        keep(a, b);
    }

    /** @param reduce false: only v written (tetrahedron face trial) */
    private void triangle(int a, int b, int c, boolean reduce) {
        double[] s = simplex;
        int ia = a * 3, ib = b * 3, ic = c * 3;
        double ax = s[ia], ay = s[ia + 1], az = s[ia + 2];
        double abx = s[ib] - ax, aby = s[ib + 1] - ay, abz = s[ib + 2] - az;
        double acx = s[ic] - ax, acy = s[ic + 1] - ay, acz = s[ic + 2] - az;
        double d1 = -(abx * ax + aby * ay + abz * az);
        double d2 = -(acx * ax + acy * ay + acz * az);
        if (d1 <= 0 && d2 <= 0) {
            vertex(a, reduce);
            return;
        }
        double bx = s[ib], by = s[ib + 1], bz = s[ib + 2];
        double d3 = -(abx * bx + aby * by + abz * bz);
        double d4 = -(acx * bx + acy * by + acz * bz);
        if (d3 >= 0 && d4 <= d3) {
            vertex(b, reduce);
            return;
        }
        double vc = d1 * d4 - d3 * d2;
        if (vc <= 0 && d1 >= 0 && d3 <= 0) {
            double t = d1 / (d1 - d3);
            edge(ax + t * abx, ay + t * aby, az + t * abz, a, b, reduce);
            return;
        }
        double cx = s[ic], cy = s[ic + 1], cz = s[ic + 2];
        double d5 = -(abx * cx + aby * cy + abz * cz);
        double d6 = -(acx * cx + acy * cy + acz * cz);
        if (d6 >= 0 && d5 <= d6) {
            vertex(c, reduce);
            return;
        }
        double vb = d5 * d2 - d1 * d6;
        if (vb <= 0 && d2 >= 0 && d6 <= 0) {
            double t = d2 / (d2 - d6);
            edge(ax + t * acx, ay + t * acy, az + t * acz, a, c, reduce);
            return;
        }
        double va = d3 * d6 - d5 * d4;
        if (va <= 0 && d4 - d3 >= 0 && d5 - d6 >= 0) {
            double t = (d4 - d3) / ((d4 - d3) + (d5 - d6));
            edge(bx + t * (cx - bx), by + t * (cy - by), bz + t * (cz - bz), b, c, reduce);
            return;
        }
        double denominator = 1 / (va + vb + vc);
        double tb = vb * denominator, tc = vc * denominator;
        v[0] = ax + abx * tb + acx * tc;
        v[1] = ay + aby * tb + acy * tc;
        v[2] = az + abz * tb + acz * tc;
        if (reduce) {
            keep(a, b, c);
        }
    }

    private void vertex(int a, boolean reduce) {
        v[0] = simplex[a * 3];
        v[1] = simplex[a * 3 + 1];
        v[2] = simplex[a * 3 + 2];
        if (reduce) {
            keep(a);
        }
    }

    private void edge(double x, double y, double z, int a, int b, boolean reduce) {
        v[0] = x;
        v[1] = y;
        v[2] = z;
        if (reduce) {
            keep(a, b);
        }
    }

    /** Faces holding the origin on their outer side; nearest wins. False: origin inside. */
    private boolean tetrahedron() {
        int[][] faces = FACES;
        double bestLength = Double.POSITIVE_INFINITY;
        int bestFace = -1;
        double bx = 0, by = 0, bz = 0;
        for (int f = 0; f < 4; f++) {
            int[] face = faces[f];
            if (!outside(face[0], face[1], face[2], face[3])) {
                continue;
            }
            triangle(face[0], face[1], face[2], false);
            double length = v[0] * v[0] + v[1] * v[1] + v[2] * v[2];
            if (length < bestLength) {
                bestLength = length;
                bestFace = f;
                bx = v[0];
                by = v[1];
                bz = v[2];
            }
        }
        if (bestFace < 0) {
            return false;
        }
        int[] face = faces[bestFace];
        triangle(face[0], face[1], face[2], true);
        v[0] = bx;
        v[1] = by;
        v[2] = bz;
        return true;
    }

    private static final int[][] FACES = {{0, 1, 2, 3}, {0, 2, 3, 1}, {0, 3, 1, 2}, {1, 3, 2, 0}};

    /** Origin and d on opposite sides of plane abc; degenerate (flat) tetrahedron => every face outside. */
    private boolean outside(int a, int b, int c, int d) {
        double[] s = simplex;
        int ia = a * 3, ib = b * 3, ic = c * 3, id = d * 3;
        double abx = s[ib] - s[ia], aby = s[ib + 1] - s[ia + 1], abz = s[ib + 2] - s[ia + 2];
        double acx = s[ic] - s[ia], acy = s[ic + 1] - s[ia + 1], acz = s[ic + 2] - s[ia + 2];
        double nx = aby * acz - abz * acy, ny = abz * acx - abx * acz, nz = abx * acy - aby * acx;
        double origin = -(s[ia] * nx + s[ia + 1] * ny + s[ia + 2] * nz);
        double other = (s[id] - s[ia]) * nx + (s[id + 1] - s[ia + 1]) * ny + (s[id + 2] - s[ia + 2]) * nz;
        double scale = Math.sqrt(nx * nx + ny * ny + nz * nz);
        return Math.abs(other) <= 1.0E-12 * scale || origin * other < 0;
    }

    private void keep(int a) {
        System.arraycopy(simplex, a * 3, simplex, 0, 3);
        points = 1;
    }

    private void keep(int a, int b) {
        double[] s = simplex;
        double x = s[b * 3], y = s[b * 3 + 1], z = s[b * 3 + 2];
        System.arraycopy(s, a * 3, s, 0, 3);
        s[3] = x;
        s[4] = y;
        s[5] = z;
        points = 2;
    }

    private void keep(int a, int b, int c) {
        double[] s = simplex;
        double[] t = w;
        double bx = s[b * 3], by = s[b * 3 + 1], bz = s[b * 3 + 2];
        t[0] = s[c * 3];
        t[1] = s[c * 3 + 1];
        t[2] = s[c * 3 + 2];
        System.arraycopy(s, a * 3, s, 0, 3);
        s[3] = bx;
        s[4] = by;
        s[5] = bz;
        System.arraycopy(t, 0, s, 6, 3);
        points = 3;
    }
}
