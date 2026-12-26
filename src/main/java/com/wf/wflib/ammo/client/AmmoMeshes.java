package com.wf.wflib.ammo.client;

import com.wf.gemrender.rig.RigGeometry;
import com.wf.wflib.ammo.api.Calibre;
import com.wf.wflib.ammo.api.CalibreKind;
import com.wf.wflib.ammo.api.CartridgeLook;
import com.wf.wflib.ammo.api.CartridgeLook.Closure;
import com.wf.wflib.ammo.api.CartridgeLook.Nose;
import com.wf.wflib.ammo.api.CaseMaterial;
import com.wf.wflib.ammo.api.ProjectileLook;
import com.wf.wflib.core.api.WFLib;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;
import com.wf.wflib.platform.ids.Ids;

/**
 * Procedural cartridge, spent case + projectile meshes: surfaces of revolution about +Z (base z = 0, nose / mouth +Z),
 * fins as boxes. Units blocks (= metres, real size). Colours rgb -> texture coordinate via {@code uv} (palette cell centre).
 */
public final class AmmoMeshes {
    static final int CARTRIDGE_SIDES = 16;
    /** Star crimp folds: one per two sides, so opened petals land on vertices. */
    private static final int STAR_FOLDS = CARTRIDGE_SIDES / 2;
    private static final float SHELL_OPENED = 1.075f;
    static final int PROJECTILE_SIDES = 16;
    private static final float MM = 0.001f;
    /** Cosine of the sharpest profile bend still shaded smooth; a bottleneck shoulder (37.6 deg) stays an edge. */
    private static final float CREASE = 0.83f;
    private static final int HULL_RIBS = 24;
    private static final float RIB_DEPTH = 0.03f;
    public static final float FLAME_LENGTH = 25;
    public static final int FLAME_CORE = 0xFFF2B0;
    public static final int FLAME = 0xFF9A30;
    public static final int FLAME_TIP = 0xE0501A;

    private AmmoMeshes() {
    }

    /** One ring of a profile; the segment arriving at it takes its colour. */
    record Ring(float z, float r, int rgb) {
    }

    public interface Uv {
        float u(int rgb);

        float v(int rgb);
    }

    static final class Mesh {
        final FloatArrayList pos = new FloatArrayList();
        final FloatArrayList nrm = new FloatArrayList();
        final FloatArrayList tex = new FloatArrayList();
        final IntArrayList idx = new IntArrayList();

        int vertex(float x, float y, float z, float nx, float ny, float nz, float u, float v) {
            pos.add(x);
            pos.add(y);
            pos.add(z);
            nrm.add(nx);
            nrm.add(ny);
            nrm.add(nz);
            tex.add(u);
            tex.add(v);
            return pos.size() / 3 - 1;
        }

        void quad(int a, int b, int c, int d) {
            idx.add(a);
            idx.add(b);
            idx.add(c);
            idx.add(a);
            idx.add(c);
            idx.add(d);
        }

        RigGeometry build() {
            return new RigGeometry(pos.toFloatArray(), nrm.toFloatArray(), tex.toFloatArray(), idx.toIntArray());
        }
    }

    /** Lathe, smooth around and along the profile up to {@link #CREASE}; base + nose caps. */
    static void lathe(Mesh m, List<Ring> rings, int sides, Uv uv) {
        float[] cos = new float[sides + 1];
        float[] sin = new float[sides + 1];
        for (int i = 0; i <= sides; i++) {
            double a = 2 * Math.PI * i / sides;
            cos[i] = (float) Math.cos(a);
            sin[i] = (float) Math.sin(a);
        }
        List<Ring[]> segments = new ArrayList<>();
        for (int s = 1; s < rings.size(); s++) {
            if (length(rings.get(s - 1), rings.get(s)) >= 1e-7f) {
                segments.add(new Ring[]{rings.get(s - 1), rings.get(s)});
            }
        }
        for (int s = 0; s < segments.size(); s++) {
            Ring p = segments.get(s)[0], q = segments.get(s)[1];
            float[] n = normal(segments.get(s));
            float[] np = s == 0 ? n : blend(n, normal(segments.get(s - 1)));
            float[] nq = s == segments.size() - 1 ? n : blend(n, normal(segments.get(s + 1)));
            float u = uv.u(q.rgb), v = uv.v(q.rgb);
            int base = m.pos.size() / 3;
            for (int i = 0; i <= sides; i++) {
                m.vertex(p.r * cos[i], p.r * sin[i], p.z, np[0] * cos[i], np[0] * sin[i], np[1], u, v);
                m.vertex(q.r * cos[i], q.r * sin[i], q.z, nq[0] * cos[i], nq[0] * sin[i], nq[1], u, v);
            }
            for (int i = 0; i < sides; i++) {
                int a = base + 2 * i;
                m.quad(a, a + 2, a + 3, a + 1);
            }
        }
        cap(m, rings.getFirst(), sides, -1, uv, cos, sin);
        cap(m, rings.getLast(), sides, 1, uv, cos, sin);
    }

    private static float length(Ring p, Ring q) {
        return (float) Math.hypot(q.z - p.z, q.r - p.r);
    }

    /** (radial, axial). */
    private static float[] normal(Ring[] segment) {
        float len = length(segment[0], segment[1]);
        return new float[]{(segment[1].z - segment[0].z) / len, (segment[0].r - segment[1].r) / len};
    }

    private static float[] blend(float[] n, float[] neighbour) {
        if (n[0] * neighbour[0] + n[1] * neighbour[1] < CREASE) {
            return n;
        }
        float x = n[0] + neighbour[0], z = n[1] + neighbour[1];
        float len = (float) Math.hypot(x, z);
        return new float[]{x / len, z / len};
    }

    /** Lengthwise ribs of a plastic hull standing on radius {@code r}, tapering out over {@code r / 4} at both ends. */
    private static void ribs(Mesh m, float z0, float z1, float r, int rgb, Uv uv) {
        float u = uv.u(rgb), v = uv.v(rgb);
        float[] z = {z0, z0 + r / 4, z1 - r / 4, z1};
        for (int k = 0; k < HULL_RIBS; k++) {
            float[][] n = new float[3][];
            int base = m.pos.size() / 3;
            for (int j = 0; j < 3; j++) {
                double a = 2 * Math.PI * (k + (j - 1) * 0.32) / HULL_RIBS;
                double lean = a + (j - 1) * 0.6;
                n[j] = new float[]{(float) Math.cos(a), (float) Math.sin(a), (float) Math.cos(lean), (float) Math.sin(lean)};
            }
            for (int i = 0; i < z.length; i++) {
                for (int j = 0; j < 3; j++) {
                    float out = j == 1 && i > 0 && i < z.length - 1 ? r * (1 + RIB_DEPTH) : r * 0.98f;
                    m.vertex(out * n[j][0], out * n[j][1], z[i], n[j][2], n[j][3], 0, u, v);
                }
            }
            for (int i = 0; i < z.length - 1; i++) {
                for (int j = 0; j < 2; j++) {
                    int a = base + 3 * i + j;
                    m.quad(a, a + 1, a + 4, a + 3);
                }
            }
        }
    }

    private static void cap(Mesh m, Ring r, int sides, int dir, Uv uv, float[] cos, float[] sin) {
        if (r.r < 1e-7f) {
            return;
        }
        float u = uv.u(r.rgb), v = uv.v(r.rgb);
        int c = m.vertex(0, 0, r.z, 0, 0, dir, u, v);
        int first = m.pos.size() / 3;
        for (int i = 0; i <= sides; i++) {
            m.vertex(r.r * cos[i], r.r * sin[i], r.z, 0, 0, dir, u, v);
        }
        for (int i = 0; i < sides; i++) {
            if (dir > 0) {
                m.idx.add(c);
                m.idx.add(first + i);
                m.idx.add(first + i + 1);
            } else {
                m.idx.add(c);
                m.idx.add(first + i + 1);
                m.idx.add(first + i);
            }
        }
    }

    /** {@code n} fins, radial span {@code r0..r1}, axial {@code z0..z1}, thickness {@code t}. */
    static void fins(Mesh m, int n, float r0, float r1, float z0, float z1, float t, int rgb, Uv uv) {
        float u = uv.u(rgb), v = uv.v(rgb);
        for (int k = 0; k < n; k++) {
            double a = 2 * Math.PI * k / n;
            float c = (float) Math.cos(a), s = (float) Math.sin(a);
            box(m, r0, r1, -t / 2, t / 2, z0, z1, c, s, u, v);
        }
    }

    /** Box in (radial x, tangential y, z), rotated by (c, s) about Z. */
    private static void box(Mesh m, float x0, float x1, float y0, float y1, float z0, float z1, float c, float s,
                            float u, float v) {
        float[][] n = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (float[] f : n) {
            float[][] q = new float[4][];
            int i = 0;
            for (int a = 0; a < 2; a++) {
                for (int b = 0; b < 2; b++) {
                    int bb = a == 0 ? b : 1 - b;
                    float x, y, z;
                    if (f[0] != 0) {
                        x = f[0] > 0 ? x1 : x0;
                        y = a == 0 ? y0 : y1;
                        z = bb == 0 ? z0 : z1;
                    } else if (f[1] != 0) {
                        y = f[1] > 0 ? y1 : y0;
                        x = a == 0 ? x0 : x1;
                        z = bb == 0 ? z0 : z1;
                    } else {
                        z = f[2] > 0 ? z1 : z0;
                        x = a == 0 ? x0 : x1;
                        y = bb == 0 ? y0 : y1;
                    }
                    q[i++] = new float[]{x, y, z};
                }
            }
            int first = -1;
            for (float[] p : q) {
                int id = m.vertex(p[0] * c - p[1] * s, p[0] * s + p[1] * c, p[2], f[0] * c - f[1] * s,
                        f[0] * s + f[1] * c, f[2], u, v);
                if (first < 0) {
                    first = id;
                }
            }
            float[] a0 = q[0], a1 = q[1], a2 = q[2];
            float cx = (a1[1] - a0[1]) * (a2[2] - a0[2]) - (a1[2] - a0[2]) * (a2[1] - a0[1]);
            float cy = (a1[2] - a0[2]) * (a2[0] - a0[0]) - (a1[0] - a0[0]) * (a2[2] - a0[2]);
            float cz = (a1[0] - a0[0]) * (a2[1] - a0[1]) - (a1[1] - a0[1]) * (a2[0] - a0[0]);
            if (cx * f[0] + cy * f[1] + cz * f[2] >= 0) {
                m.quad(first, first + 1, first + 2, first + 3);
            } else {
                m.quad(first, first + 3, first + 2, first + 1);
            }
        }
    }

    /**
     * Nose {@code z0 -> z1}: {@code r cos(t pi/2)^p}, {@code t = f (1 - meplat)}; last {@code tipFrac} tip-coloured.
     */
    static void ogive(List<Ring> out, float z0, float z1, float r, float p, float meplat, int body, int tip,
                      float tipFrac) {
        int steps = 8;
        float tipFrom = 1 - tipFrac;
        float prev = 0;
        for (int i = 1; i <= steps; i++) {
            float f = (float) i / steps;
            if (tip != body && prev < tipFrom && f > tipFrom) {
                float rt = radius(r, p, tipFrom * (1 - meplat));
                out.add(new Ring(z0 + (z1 - z0) * tipFrom, rt, body));
                out.add(new Ring(z0 + (z1 - z0) * tipFrom, rt, tip));
            }
            float rr = radius(r, p, f * (1 - meplat));
            out.add(new Ring(z0 + (z1 - z0) * f, i == steps ? Math.max(rr, r * 0.04f) : rr, f > tipFrom ? tip : body));
            prev = f;
        }
    }

    private static float radius(float r, float p, float t) {
        return (float) (r * Math.pow(Math.cos(t * Math.PI / 2), p));
    }

    /** Projectile in flight, blocks. */
    public static RigGeometry projectile(ProjectileLook look, Uv uv) {
        Mesh m = new Mesh();
        float l = look.lengthMm() * MM, r = look.diameterMm() * MM / 2;
        int body = look.body(), band = look.band(), tip = look.tip() < 0 ? body : look.tip();
        List<Ring> rs = new ArrayList<>();
        switch (look.shape()) {
            case BULLET -> {
                rs.add(new Ring(0, r * 0.78f, body));
                rs.add(new Ring(0.12f * l, r, body));
                rs.add(new Ring(0.5f * l, r, body));
                ogive(rs, 0.5f * l, l, r, 0.9f, 0.02f, body, tip, 0.3f);
            }
            case SHELL -> {
                rs.add(new Ring(0, r * 0.9f, body));
                rs.add(new Ring(0.05f * l, r, body));
                rs.add(new Ring(0.16f * l, r, body));
                rs.add(new Ring(0.16f * l, r * 1.04f, band));
                rs.add(new Ring(0.24f * l, r * 1.04f, band));
                rs.add(new Ring(0.24f * l, r, body));
                rs.add(new Ring(0.55f * l, r, body));
                ogive(rs, 0.55f * l, 0.92f * l, r, 0.8f, 0.25f, body, body, 0f);
                float rf = rs.getLast().r();
                rs.add(new Ring(rs.getLast().z(), rf, tip));
                rs.add(new Ring(l, rf * 0.55f, tip));
            }
            case GRENADE, FUZED, CANISTER, SHOT -> {
                rs.add(new Ring(0, r * 0.92f, body));
                rs.add(new Ring(0.04f * l, r, body));
                rs.add(new Ring(0.2f * l, r, body));
                grenade(rs, m, look.shape(), 0.2f * l, l, r, body, band, tip, uv);
            }
            case STUDDED -> {
                float base = 0.2f * l;
                rs.add(new Ring(0, r * 0.66f, ProjectileLook.DARK));
                rs.add(new Ring(0.02f * l, r * 0.74f, ProjectileLook.STEEL));
                rs.add(new Ring(base, r * 0.74f, ProjectileLook.STEEL));
                fins(m, 10, r * 0.7f, r * 0.77f, 0.06f * l, 0.14f * l, r * 0.2f, ProjectileLook.DARK, uv);
                fins(m, 12, r * 0.9f, r * 1.05f, base + 0.05f * l, base + 0.27f * l, r * 0.16f, band, uv);
                grenade(rs, m, look.shape(), base, l, r, body, band, tip, uv);
            }
            case DISCHARGER -> {
                float base = 0.16f * l, dome = 0.74f * l;
                rs.add(new Ring(0, r * 0.5f, ProjectileLook.STEEL));
                rs.add(new Ring(base, r * 0.5f, ProjectileLook.STEEL));
                rs.add(new Ring(base, r * 0.94f, body));
                rs.add(new Ring(dome, r * 0.94f, body));
                rs.add(new Ring(dome, r, band));
                rs.add(new Ring(dome + 0.05f * l, r, band));
                rs.add(new Ring(dome + 0.05f * l, r * 0.94f, tip));
                ogive(rs, dome + 0.05f * l, l, r * 0.94f, 0.5f, 0.3f, tip, tip, 0);
                fins(m, 12, r * 0.9f, r, base + 0.04f * l, dome - 0.03f * l, r * 0.14f, body, uv);
            }
            case DART -> {
                rs.add(new Ring(0, r * 0.9f, body));
                rs.add(new Ring(0.02f * l, r, body));
                rs.add(new Ring(0.86f * l, r, body));
                rs.add(new Ring(0.86f * l, r, tip));
                rs.add(new Ring(l, r * 0.15f, tip));
                fins(m, 6, r * 0.8f, r * 3.2f, 0.0f, 0.13f * l, r * 0.35f, band, uv);
            }
            case FINNED -> {
                float boom = r * 0.32f;
                rs.add(new Ring(0, boom, body));
                rs.add(new Ring(0.3f * l, boom, body));
                rs.add(new Ring(0.42f * l, r, body));
                rs.add(new Ring(0.62f * l, r, body));
                rs.add(new Ring(0.8f * l, r * 0.32f, body));
                rs.add(new Ring(0.8f * l, r * 0.13f, tip));
                rs.add(new Ring(l, r * 0.13f, tip));
                fins(m, 6, boom * 0.9f, r * 0.95f, 0.0f, 0.12f * l, r * 0.06f, band, uv);
            }
            case ROCKET -> {
                float tube = Math.min(r, 20 * MM);
                rs.add(new Ring(0, nozzle(look), ProjectileLook.DARK));
                rs.add(new Ring(0.03f * l, tube, body));
                rs.add(new Ring(0.55f * l, tube, body));
                rs.add(new Ring(0.62f * l, r, body));
                rs.add(new Ring(0.76f * l, r, body));
                ogive(rs, 0.76f * l, 0.95f * l, r, 0.9f, 0.18f, body, body, 0f);
                float rf = rs.getLast().r();
                rs.add(new Ring(rs.getLast().z(), rf * 0.7f, tip));
                rs.add(new Ring(l, rf * 0.5f, tip));
                fins(m, 4, tube * 0.95f, Math.max(r, tube * 2.1f), 0.01f * l, 0.12f * l, tube * 0.08f, band, uv);
            }
        }
        lathe(m, rs, PROJECTILE_SIDES, uv);
        return m.build();
    }

    /** Grenade forward of the case mouth / base, {@code z0 -> z1}. */
    private static void grenade(List<Ring> rs, Mesh m, ProjectileLook.Shape shape, float z0, float z1, float r,
                                int body, int band, int tip, Uv uv) {
        float e = z1 - z0;
        if (shape == ProjectileLook.Shape.SHOT) {
            float ball = 0.32f * r, lip = z1 - 1.65f * ball;
            rs.add(new Ring(z0, r, body));
            rs.add(new Ring(z0 + e * 0.3f, r, body));
            rs.add(new Ring(z0 + e * 0.3f, r * 1.03f, band));
            rs.add(new Ring(z0 + e * 0.45f, r * 1.03f, band));
            rs.add(new Ring(z0 + e * 0.45f, r * 0.97f, tip));
            rs.add(new Ring(lip, r * 0.97f, tip));
            for (int i = 0; i < 7; i++) {
                double a = Math.PI * i / 3;
                float out = i == 6 ? 0 : 0.64f * r;
                shot(m, out * (float) Math.cos(a), out * (float) Math.sin(a), z1 - ball, ball, uv);
            }
            return;
        }
        boolean canister = shape == ProjectileLook.Shape.CANISTER;
        if (shape != ProjectileLook.Shape.STUDDED) {
            rs.add(new Ring(z0, r * 1.03f, canister ? body : band));
            rs.add(new Ring(z0 + e * 0.12f, r * 1.03f, canister ? body : band));
        }
        if (canister) {
            rs.add(new Ring(z0 + e * 0.12f, r * 0.98f, body));
            rs.add(new Ring(z0 + e * 0.3f, r * 0.98f, body));
            rs.add(new Ring(z0 + e * 0.3f, r * 0.98f, band));
            rs.add(new Ring(z0 + e * 0.48f, r * 0.98f, band));
            rs.add(new Ring(z0 + e * 0.48f, r * 0.98f, body));
            rs.add(new Ring(z0 + e * 0.64f, r * 0.98f, body));
            rs.add(new Ring(z0 + e * 0.64f, r * 0.9f, tip));
            rs.add(new Ring(z1 - 0.16f * r, r * 0.9f, tip));
            rs.add(new Ring(z1, r * 0.74f, tip));
            return;
        }
        if (shape == ProjectileLook.Shape.GRENADE) {
            rs.add(new Ring(z0 + e * 0.12f, r * 0.97f, body));
            rs.add(new Ring(z0 + e * 0.42f, r * 0.97f, body));
            rs.add(new Ring(z0 + e * 0.42f, r * 0.88f, tip));
            rs.add(new Ring(z0 + e * 0.5f, r * 0.88f, tip));
            ogive(rs, z0 + e * 0.5f, z1, r * 0.88f, 0.55f, 0.12f, tip, tip, 0);
            return;
        }
        float fuze = z0 + e * 0.66f, step = z0 + e * 0.8f;
        rs.add(new Ring(z0 + e * 0.12f, r * 0.97f, body));
        rs.add(new Ring(z0 + e * 0.4f, r * 0.97f, body));
        rs.add(new Ring(fuze - e * 0.1f, r * 0.8f, body));
        rs.add(new Ring(fuze, r * 0.66f, body));
        rs.add(new Ring(fuze, r * 0.7f, ProjectileLook.ALUMINIUM));
        rs.add(new Ring(step, r * 0.6f, ProjectileLook.ALUMINIUM));
        rs.add(new Ring(step, r * 0.46f, tip));
        rs.add(new Ring(z1 - e * 0.05f, r * 0.36f, tip));
        rs.add(new Ring(z1, r * 0.2f, tip));
    }

    /** Ball, centre {@code (x, y, z)}. */
    private static void shot(Mesh m, float x, float y, float z, float r, Uv uv) {
        int from = m.pos.size();
        List<Ring> rs = new ArrayList<>();
        for (int i = 0; i <= 6; i++) {
            double a = Math.PI * i / 6;
            rs.add(new Ring(z - r * (float) Math.cos(a), i % 6 == 0 ? 0 : r * (float) Math.sin(a), ProjectileLook.ALUMINIUM));
        }
        lathe(m, rs, 8, uv);
        for (int i = from; i < m.pos.size(); i += 3) {
            m.pos.set(i, m.pos.getFloat(i) + x);
            m.pos.set(i + 1, m.pos.getFloat(i + 1) + y);
        }
    }

    /** Motor flame behind the nozzle (z <= 0), tip at {@code -FLAME_LENGTH x} nozzle radius. */
    public static RigGeometry flame(ProjectileLook look, Uv uv) {
        float rn = nozzle(look);
        float l = FLAME_LENGTH * rn;
        Mesh m = new Mesh();
        lathe(m, List.of(new Ring(-l, 0, FLAME_TIP), new Ring(-0.55f * l, 1.25f * rn, FLAME),
                new Ring(-0.12f * l, 1.1f * rn, FLAME_CORE), new Ring(0, rn, FLAME_CORE)), PROJECTILE_SIDES, uv);
        return m.build();
    }

    /** Rocket nozzle radius = the ring at z 0 of {@link ProjectileLook.Shape#ROCKET}. */
    static float nozzle(ProjectileLook look) {
        return Math.min(look.diameterMm() * MM / 2, 20 * MM) * 0.8f;
    }

    /** Material-coloured round with a {@code bulletRgb} bullet, no variant detail. */
    public static RigGeometry cartridge(Calibre c, ProjectileLook look, int bulletRgb, Uv uv) {
        boolean shell = c.kind() == CalibreKind.SHOTSHELL;
        boolean small = c.kind() == CalibreKind.PISTOL || c.kind() == CalibreKind.RIFLE;
        CaseMaterial mat = c.caseMaterial();
        return cartridge(c, look, new CartridgeLook(mat.rgb, shell ? CaseMaterial.BRASS.rgb : mat.rgb,
                mat.steel() ? ProjectileLook.COPPER : CartridgeLook.PRIMER_BRASS, CartridgeLook.NONE,
                CartridgeLook.NONE, Nose.FMJ, small ? bulletRgb : look.body(),
                look.tip() >= 0 ? look.tip() : look.visible() ? look.body() : CartridgeLook.NONE,
                small ? CartridgeLook.NONE : look.band(), shell ? Closure.ROLL_CRIMP : Closure.BULLET, false), uv);
    }

    /** Live round: case (none for caseless) + the exposed projectile; base z 0, z max = overall length. */
    public static RigGeometry cartridge(Calibre c, ProjectileLook look, CartridgeLook cl, Uv uv) {
        if (!c.hasCase()) {
            return projectile(look, uv);
        }
        Mesh m = new Mesh();
        List<Ring> rs = new ArrayList<>();
        if (c.kind() == CalibreKind.SHOTSHELL) {
            shell(rs, m, c, cl, false, uv);
        } else {
            metalCase(rs, c, cl, false);
            float len = c.caseLengthMm() * MM, oal = c.overallMm() * MM;
            float neck = c.neckMm() * MM / 2, b = c.bulletMm() * MM / 2;
            if (oal > len + 1e-6f) {
                rs.add(new Ring(len, b, cl.sealantRgb() >= 0 ? cl.sealantRgb() : dim(cl.caseRgb())));
                nose(rs, m, c, look, cl, len, oal, b, neck, uv);
            } else {
                rs.add(new Ring(len, b, cl.caseRgb()));
            }
            lathe(m, rs, CARTRIDGE_SIDES, uv);
        }
        return m.build();
    }

    /**
     * Spent case, frame of {@link #cartridge}: struck primer, open mouth; shotshell: crimp opened, hull
     * {@link #casingLengthMm} long. Calibres with a {@code Casing} only.
     */
    public static RigGeometry casing(Calibre c, CartridgeLook cl, Uv uv) {
        Mesh m = new Mesh();
        List<Ring> rs = new ArrayList<>();
        if (c.kind() == CalibreKind.SHOTSHELL) {
            shell(rs, m, c, cl, true, uv);
        } else {
            metalCase(rs, c, cl, true);
            float len = c.caseLengthMm() * MM, neck = c.neckMm() * MM / 2, b = c.bulletMm() * MM / 2;
            float inner = Math.min(Math.max(0.98f * b, 0.85f * neck), 0.94f * neck);
            rs.add(new Ring(len, inner, dim(cl.caseRgb())));
            rs.add(new Ring(0.3f * len, inner, deep(cl.caseRgb())));
            rs.add(new Ring(0.3f * len, 0, deep(cl.caseRgb())));
            lathe(m, rs, CARTRIDGE_SIDES, uv);
        }
        return m.build();
    }

    /** Spent length: a fired shotshell's crimp unrolls (65 -> 70 mm). */
    public static float casingLengthMm(Calibre c) {
        return c.kind() == CalibreKind.SHOTSHELL ? c.caseLengthMm() * SHELL_OPENED : c.caseLengthMm();
    }

    /** One per distinct {@link #casing} mesh: variants differing only in the projectile share it. */
    public static ResourceLocation casingKey(Calibre c, CartridgeLook cl) {
        return Ids.of(WFLib.MODID, String.format(Locale.ROOT,
                "ammo/casing/%s/%s/%06x_%06x_%06x_%06x_%s%s", c.id().getNamespace(), c.id().getPath(), cl.caseRgb(),
                cl.headRgb(), cl.primerRgb(), cl.annulusRgb(), cl.closure().name().toLowerCase(Locale.ROOT),
                cl.rimfire() ? "_rimfire" : ""));
    }

    /** Colours any mesh may use. */
    public static IntStream colours() {
        return IntStream.of(ProjectileLook.OLIVE, ProjectileLook.COPPER, ProjectileLook.STEEL, ProjectileLook.DARK,
                ProjectileLook.ALUMINIUM, CartridgeLook.LEAD, FLAME_CORE, FLAME, FLAME_TIP);
    }

    /** Colours one variant's meshes use besides {@link #colours()}. */
    public static IntStream colours(ProjectileLook look, CartridgeLook cl) {
        return IntStream.concat(IntStream.of(look.body(), look.band(), look.tip(), dim(cl.caseRgb()),
                deep(cl.caseRgb()), dim(cl.headRgb()), deep(cl.headRgb())), cl.colours()).filter(rgb -> rgb >= 0);
    }

    private static int dim(int rgb) {
        return shade(rgb, 0.7f);
    }

    private static int deep(int rgb) {
        return shade(rgb, 0.4f);
    }

    private static int shade(int rgb, float f) {
        return (int) ((rgb >> 16 & 0xFF) * f) << 16 | (int) ((rgb >> 8 & 0xFF) * f) << 8 | (int) ((rgb & 0xFF) * f);
    }

    /** Base face out to the rim: primer in its pocket (fired: struck); rimfire: none (fired: rim dent). */
    private static void base(List<Ring> rs, Calibre c, CartridgeLook cl, boolean fired, float rim) {
        int head = cl.headRgb();
        if (cl.rimfire()) {
            rs.add(new Ring(0, 0, head));
            if (fired) {
                rs.add(new Ring(0, rim * 0.55f, head));
                rs.add(new Ring(0, rim * 0.85f, deep(head)));
            }
        } else {
            float p = c.caseMm() * MM / 2 * switch (c.kind()) {
                case PISTOL, RIFLE -> 0.44f;
                case AUTOCANNON -> 0.35f;
                case SHOTSHELL -> 0.3f;
                case GRENADE, TANK, ROCKET -> 0.25f;
            };
            if (fired) {
                float dent = Math.max(0.35f * MM, 0.15f * p);
                rs.add(new Ring(dent, 0, ProjectileLook.DARK));
                rs.add(new Ring(dent, 0.42f * p, ProjectileLook.DARK));
                rs.add(new Ring(0, 0.42f * p, ProjectileLook.DARK));
            } else {
                rs.add(new Ring(0, 0, cl.primerRgb()));
            }
            int pocket = cl.annulusRgb() >= 0 ? cl.annulusRgb() : deep(head);
            rs.add(new Ring(0, p, cl.primerRgb()));
            rs.add(new Ring(0.15f * p, 1.14f * p, pocket));
            rs.add(new Ring(0, 1.3f * p, pocket));
        }
        rs.add(new Ring(0, rim * 0.94f, head));
    }

    /** Metal case up to the outer edge of the mouth; fired: sooted neck. */
    private static void metalCase(List<Ring> rs, Calibre c, CartridgeLook cl, boolean fired) {
        int body = cl.caseRgb(), head = cl.headRgb();
        float len = c.caseLengthMm() * MM;
        float rim = c.rimMm() * MM / 2, h = c.caseMm() * MM / 2, neck = c.neckMm() * MM / 2;
        float rimLen = c.caseMm() * MM * 0.08f;
        base(rs, c, cl, fired, rim);
        rs.add(new Ring(rimLen * 0.3f, rim, head));
        rs.add(new Ring(rimLen, rim, head));
        float z = rimLen;
        if (rim < h * 1.05f) {
            rs.add(new Ring(z, h * 0.82f, dim(head)));
            z += rimLen;
            rs.add(new Ring(z, h * 0.82f, dim(head)));
            z += rimLen * 0.6f;
        }
        rs.add(new Ring(z, h, head));
        boolean bottleneck = neck < h * 0.93f;
        float neckLen = bottleneck ? Math.min(c.bulletMm() * MM, len * 0.2f) : len * 0.14f;
        float wall = len - neckLen - (bottleneck ? (h - neck) * 1.3f : 0);
        float wallR = bottleneck ? h * 0.97f : h + (neck - h) * (wall - z) / (len - z);
        if (head != body) {
            float split = Math.max(z, 0.18f * len);
            rs.add(new Ring(split, h + (wallR - h) * (split - z) / (wall - z), head));
        }
        rs.add(new Ring(wall, wallR, body));
        if (bottleneck) {
            rs.add(new Ring(len - neckLen, neck, body));
        }
        rs.add(new Ring(len, neck, fired ? dim(body) : body));
    }

    /** Whole shotshell, lathed here (crimp folds and petals are added around it). */
    private static void shell(List<Ring> rs, Mesh m, Calibre c, CartridgeLook cl, boolean fired, Uv uv) {
        float len = (fired ? casingLengthMm(c) : c.caseLengthMm()) * MM;
        float rim = c.rimMm() * MM / 2, h = c.caseMm() * MM / 2, r = h * 0.97f;
        float rimLen = c.caseLengthMm() * MM * 0.025f, brass = c.caseLengthMm() * MM * 0.22f;
        int hull = cl.caseRgb(), head = cl.headRgb();
        base(rs, c, cl, fired, rim);
        rs.add(new Ring(rimLen * 0.3f, rim, head));
        rs.add(new Ring(rimLen, rim, head));
        rs.add(new Ring(rimLen, h, head));
        rs.add(new Ring(brass, h, head));
        rs.add(new Ring(brass, r, hull));
        ribs(m, brass + 1.5f * MM, c.caseLengthMm() * MM - 10 * MM, r, hull, uv);
        if (fired) {
            switch (cl.closure()) {
                case STAR_CRIMP -> {
                    rs.add(new Ring(len - 7 * MM, r, hull));
                    rs.add(new Ring(len, r * 0.95f, dim(hull)));
                }
                case ROLL_CRIMP -> {
                    rs.add(new Ring(len - 3 * MM, r, hull));
                    rs.add(new Ring(len - 1.5f * MM, h, dim(hull)));
                    rs.add(new Ring(len, r, dim(hull)));
                }
                case BULLET, CARD -> rs.add(new Ring(len, r, hull));
            }
            rs.add(new Ring(len, r * 0.87f, dim(hull)));
            rs.add(new Ring(brass, r * 0.87f, deep(hull)));
            rs.add(new Ring(brass, 0, deep(hull)));
            lathe(m, rs, CARTRIDGE_SIDES, uv);
            if (cl.closure() == Closure.STAR_CRIMP) {
                petals(m, len, 3 * MM);
            }
            return;
        }
        rs.add(new Ring(len - 1.2f * MM, r, hull));
        rs.add(new Ring(len, r * 0.93f, hull));
        rs.add(new Ring(len, r * 0.84f, hull));
        switch (cl.closure()) {
            case STAR_CRIMP -> {
                float z = len - 1.2f * MM;
                rs.add(new Ring(z, r * 0.82f, dim(hull)));
                rs.add(new Ring(z, r * 0.14f, hull));
                rs.add(new Ring(z - 1.5f * MM, r * 0.09f, deep(hull)));
                rs.add(new Ring(z - 1.5f * MM, 0, deep(hull)));
                fins(m, STAR_FOLDS, r * 0.1f, r * 0.82f, z, z + 0.5f * MM, 0.9f * MM, deep(hull), uv);
            }
            case ROLL_CRIMP, BULLET -> {
                int slug = cl.jacketRgb();
                boolean pointed = cl.nose() == Nose.PENETRATOR;
                float z = len - (pointed ? 9 : 3.5f) * MM;
                rs.add(new Ring(z, r * 0.82f, dim(hull)));
                rs.add(new Ring(z, r * 0.76f, deep(hull)));
                if (pointed) {
                    rs.add(new Ring(z + 2 * MM, r * 0.68f, slug));
                    rs.add(new Ring(len - 0.4f * MM, r * 0.1f, slug));
                    rs.add(new Ring(len - 0.4f * MM, 0, slug));
                } else {
                    rs.add(new Ring(z + 1.6f * MM, r * 0.7f, slug));
                    rs.add(new Ring(z + 2.6f * MM, r * 0.52f, slug));
                    rs.add(new Ring(z + 3.1f * MM, r * 0.28f, slug));
                    rs.add(new Ring(z + 3.2f * MM, 0, slug));
                }
            }
            case CARD -> {
                float z = len - 2.5f * MM;
                rs.add(new Ring(z, r * 0.84f, dim(hull)));
                rs.add(new Ring(z, 0, cl.jacketRgb()));
            }
        }
        lathe(m, rs, CARTRIDGE_SIDES, uv);
    }

    /** Opened star crimp: every other side of the mouth ring drops {@code depth}. */
    private static void petals(Mesh m, float mouth, float depth) {
        for (int i = 0; i < m.pos.size(); i += 3) {
            if (m.pos.getFloat(i + 2) == mouth) {
                double side = Math.atan2(m.pos.getFloat(i + 1), m.pos.getFloat(i)) * CARTRIDGE_SIDES / (2 * Math.PI);
                if ((Math.round(side) & 1) != 0) {
                    m.pos.set(i + 2, mouth - depth);
                }
            }
        }
    }

    /** Exposed projectile from the case mouth. */
    private static void nose(List<Ring> rs, Mesh m, Calibre c, ProjectileLook look, CartridgeLook cl, float z0,
                             float z1, float b, float neck, Uv uv) {
        float e = z1 - z0;
        switch (c.kind()) {
            case PISTOL, RIFLE, SHOTSHELL -> bullet(rs, c.kind() == CalibreKind.PISTOL, cl, z0, z1, b, neck);
            case GRENADE -> grenade(rs, m, look.shape(), z0, z1, b, cl.jacketRgb(),
                    cl.bandRgb() < 0 ? cl.jacketRgb() : cl.bandRgb(), cl.tipRgb() < 0 ? cl.jacketRgb() : cl.tipRgb(), uv);
            default -> {
                int body = cl.jacketRgb();
                int band = cl.bandRgb() < 0 ? body : cl.bandRgb();
                int tip = cl.tipRgb() < 0 ? body : cl.tipRgb();
                if (look.shape() == ProjectileLook.Shape.DART) {
                    float rod = look.diameterMm() * MM / 2;
                    rs.add(new Ring(z0, b, band));
                    rs.add(new Ring(z0 + e * 0.35f, b, band));
                    rs.add(new Ring(z0 + e * 0.35f, rod, body));
                    rs.add(new Ring(z0 + e * 0.9f, rod, body));
                    rs.add(new Ring(z1, rod * 0.15f, tip));
                } else if (look.shape() == ProjectileLook.Shape.FINNED) {
                    rs.add(new Ring(z0, b, body));
                    rs.add(new Ring(z0 + e * 0.35f, b, body));
                    rs.add(new Ring(z0 + e * 0.75f, b * 0.32f, body));
                    rs.add(new Ring(z0 + e * 0.75f, b * 0.13f, tip));
                    rs.add(new Ring(z1, b * 0.13f, tip));
                } else {
                    rs.add(new Ring(z0, b * 1.03f, band));
                    rs.add(new Ring(z0 + e * 0.08f, b * 1.03f, band));
                    rs.add(new Ring(z0 + e * 0.08f, b, body));
                    rs.add(new Ring(z0 + e * 0.35f, b, body));
                    ogive(rs, z0 + e * 0.35f, z1, b, 0.8f, 0.05f, body, tip, 0.2f);
                }
            }
        }
    }

    /** Small-arms bullet: sealant ring, jacket, band, tip. Fractions of the exposed length. */
    private static void bullet(List<Ring> rs, boolean pistol, CartridgeLook cl, float z0, float z1, float b,
                               float neck) {
        float e = z1 - z0;
        Nose n = cl.nose();
        int jacket = cl.jacketRgb();
        float from = 0;
        if (cl.sealantRgb() >= 0) {
            from = Math.min(0.14f, b * 0.4f / e);
            float r = Math.min(b * 1.04f, neck);
            rs.add(new Ring(z0, r, cl.sealantRgb()));
            rs.add(new Ring(z0 + from * e, r, cl.sealantRgb()));
            rs.add(new Ring(z0 + from * e, b, cl.sealantRgb()));
        }
        if (n == Nose.SABOT) {
            int sabot = cl.tipRgb() >= 0 ? cl.tipRgb() : ProjectileLook.DARK;
            rs.add(new Ring(z0 + e * 0.42f, b, sabot));
            rs.add(new Ring(z0 + e * 0.55f, b * 0.65f, sabot));
            rs.add(new Ring(z0 + e * 0.55f, b * 0.34f, sabot));
            rs.add(new Ring(z0 + e * 0.78f, b * 0.34f, jacket));
            rs.add(new Ring(z1, b * 0.04f, jacket));
            return;
        }
        float shank = n == Nose.LEAD ? 0.3f : pistol ? 0.15f : 0.25f;
        float p = n == Nose.LEAD ? 0.5f : pistol ? 0.55f : 0.9f;
        float meplat = switch (n) {
            case HOLLOW_POINT -> 0.45f;
            case OPEN_TIP -> 0.22f;
            case SOFT_POINT -> pistol ? 0.3f : 0.15f;
            case LEAD -> 0.22f;
            case FMJ, PENETRATOR, SABOT -> pistol ? 0.12f : 0.02f;
        };
        int tip = cl.tipRgb() >= 0 ? cl.tipRgb() : switch (n) {
            case SOFT_POINT -> CartridgeLook.LEAD;
            case PENETRATOR -> ProjectileLook.STEEL;
            default -> jacket;
        };
        float tipFrom = 0.6f;
        float bandFrom = cl.bandRgb() >= 0 ? tipFrom - 0.2f : tipFrom;
        float[] at = new float[11];
        at[0] = shank;
        for (int i = 1; i <= 8; i++) {
            at[i] = shank + (1 - shank) * i / 8;
        }
        at[9] = bandFrom;
        at[10] = tipFrom;
        Arrays.sort(at);
        float core = radius(b, p, (tipFrom - shank) / (1 - shank) * (1 - meplat));
        for (float f : at) {
            if (f <= from + 1e-3f) {
                continue;
            }
            float mid = (from + f) / 2;
            float r = f <= shank ? b : radius(b, p, (f - shank) / (1 - shank) * (1 - meplat));
            if (n == Nose.PENETRATOR && f > tipFrom) {
                r = core + (b * 0.08f - core) * (f - tipFrom) / (1 - tipFrom);
            }
            rs.add(new Ring(f == 1 ? z1 : z0 + e * f, Math.max(r, b * 0.04f),
                    mid > tipFrom ? tip : mid > bandFrom ? cl.bandRgb() : jacket));
            from = f;
        }
        if (n == Nose.HOLLOW_POINT || n == Nose.OPEN_TIP) {
            float r = rs.getLast().r();
            float depth = (n == Nose.HOLLOW_POINT ? 0.2f : 0.12f) * e;
            rs.add(new Ring(z1, r * 0.65f, tip));
            rs.add(new Ring(z1 - depth, r * 0.45f, ProjectileLook.DARK));
            rs.add(new Ring(z1 - depth, 0, ProjectileLook.DARK));
        }
    }
}
