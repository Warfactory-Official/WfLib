package com.wf.wflib.mist.spray;

import com.wf.wflib.mist.api.spray.SprayJet;
import com.wf.wflib.mist.api.spray.SprayLook;
import com.wf.wflib.mist.api.spray.SprayPayload;
import com.wf.wflib.mist.api.spray.SprayStream;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/** Parcels in flight, struct of arrays, swap-remove. Both sides: same {@link #move}/{@link #drift} recurrence. */
public final class SprayBatch {

    /** {@link #mix} hash cell and reach cap, blocks. */
    static final double MIX_CELL = 4;
    /** {@link SprayJet.Surface#SLIDE}: tangential speed lost = this x normal speed at contact (Coulomb). */
    static final double SLIDE_FRICTION = 0.3;
    /** {@link SprayJet.Surface#SLIDE}: below this speed, blocks/tick, the parcel ends. */
    static final double SLIDE_MIN = 0.02;
    /** Off the contact face after a slide, blocks. */
    private static final double SLIDE_LIFT = 1.0e-3;

    public int size;
    public double[] x = new double[64];
    public double[] y = new double[64];
    public double[] z = new double[64];
    public double[] vx = new double[64];
    public double[] vy = new double[64];
    public double[] vz = new double[64];
    public int[] age = new int[64];
    public boolean[] burning = new boolean[64];
    public SprayJet[] jet = new SprayJet[64];
    public Fluid[] fluid = new Fluid[64];
    @Nullable
    public SprayPayload[] payload = new SprayPayload[64];
    /** Server only. */
    @Nullable
    SprayStream[] stream = new SprayStream[64];
    /** Client only: shooter's entity id. */
    public int[] owner = new int[64];
    /** Client only. */
    @Nullable
    public SprayLook[] look = new SprayLook[64];
    /** Client only: billboard spin seed in [-1, 1): start angle + rate ({@code SprayRenderer}). */
    public float[] spin = new float[64];

    /** {@link #mix} scratch. */
    private final Long2ObjectOpenHashMap<IntArrayList> flames = new Long2ObjectOpenHashMap<>();
    private final IntArrayList mixed = new IntArrayList();

    /** {@link #move} output. */
    public double tx, ty, tz;

    public int size() {
        return size;
    }

    public int add(double px, double py, double pz, double pvx, double pvy, double pvz, SprayJet j, Fluid f,
            @Nullable SprayPayload p, @Nullable SprayStream s, int ownerId, boolean lit) {
        if (size == x.length) {
            int n = size * 2;
            x = Arrays.copyOf(x, n);
            y = Arrays.copyOf(y, n);
            z = Arrays.copyOf(z, n);
            vx = Arrays.copyOf(vx, n);
            vy = Arrays.copyOf(vy, n);
            vz = Arrays.copyOf(vz, n);
            age = Arrays.copyOf(age, n);
            burning = Arrays.copyOf(burning, n);
            jet = Arrays.copyOf(jet, n);
            fluid = Arrays.copyOf(fluid, n);
            payload = Arrays.copyOf(payload, n);
            stream = Arrays.copyOf(stream, n);
            owner = Arrays.copyOf(owner, n);
            look = Arrays.copyOf(look, n);
            spin = Arrays.copyOf(spin, n);
        }
        int i = size++;
        x[i] = px;
        y[i] = py;
        z[i] = pz;
        vx[i] = pvx;
        vy[i] = pvy;
        vz[i] = pvz;
        age[i] = 0;
        burning[i] = lit;
        jet[i] = j;
        fluid[i] = f;
        payload[i] = p;
        stream[i] = s;
        owner[i] = ownerId;
        look[i] = null;
        return i;
    }

    public void remove(int i) {
        int last = --size;
        x[i] = x[last];
        y[i] = y[last];
        z[i] = z[last];
        vx[i] = vx[last];
        vy[i] = vy[last];
        vz[i] = vz[last];
        age[i] = age[last];
        burning[i] = burning[last];
        jet[i] = jet[last];
        fluid[i] = fluid[last];
        payload[i] = payload[last];
        stream[i] = stream[last];
        owner[i] = owner[last];
        look[i] = look[last];
        spin[i] = spin[last];
        look[last] = null;
        jet[last] = null;
        fluid[last] = null;
        payload[last] = null;
        stream[last] = null;
    }

    public void clear() {
        Arrays.fill(jet, 0, size, null);
        Arrays.fill(fluid, 0, size, null);
        Arrays.fill(payload, 0, size, null);
        Arrays.fill(stream, 0, size, null);
        Arrays.fill(look, 0, size, null);
        size = 0;
    }

    public float radius(int i) {
        return jet[i].radius(age[i]);
    }

    /** Ages parcel {@code i}; false => past its life. */
    public boolean age(int i) {
        return ++age[i] <= jet[i].maxAge();
    }

    /** This tick's segment end into {@link #tx}; null or the block contact on it (end moved there). */
    @Nullable
    public BlockHitResult move(Level level, int i) {
        Vec3 from = new Vec3(x[i], y[i], z[i]);
        Vec3 to = new Vec3(x[i] + vx[i], y[i] + vy[i], z[i] + vz[i]);
        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                CollisionContext.empty()));
        if (hit.getType() == HitResult.Type.MISS) {
            tx = to.x;
            ty = to.y;
            tz = to.z;
            return null;
        }
        Vec3 at = hit.getLocation();
        tx = at.x;
        ty = at.y;
        tz = at.z;
        return hit;
    }

    /**
     * At {@link #tx} after {@code hit}; false => the parcel ends there. SLIDE: the tick's remaining fraction is spent
     * along the surface at the slid velocity (else a riding parcel advances only to the next floor contact), stopped
     * by a second face without friction.
     */
    public boolean land(Level level, int i, BlockHitResult hit) {
        if (jet[i].surface() == SprayJet.Surface.STOP) {
            return false;
        }
        double seg = Math.sqrt(vx[i] * vx[i] + vy[i] * vy[i] + vz[i] * vz[i]);
        double rem = seg > 0 ? 1 - Math.sqrt((tx - x[i]) * (tx - x[i]) + (ty - y[i]) * (ty - y[i])
                + (tz - z[i]) * (tz - z[i])) / seg : 0;
        Vec3 n = Vec3.atLowerCornerOf(hit.getDirection().getNormal());
        double dot = vx[i] * n.x + vy[i] * n.y + vz[i] * n.z;
        double ux = vx[i] - n.x * dot, uy = vy[i] - n.y * dot, uz = vz[i] - n.z * dot;
        double t = Math.sqrt(ux * ux + uy * uy + uz * uz);
        double keep = t > 0 ? Math.max(0, 1 - SLIDE_FRICTION * Math.abs(dot) / t) : 0;
        vx[i] = ux * keep;
        vy[i] = uy * keep;
        vz[i] = uz * keep;
        Vec3 from = new Vec3(tx + n.x * SLIDE_LIFT, ty + n.y * SLIDE_LIFT, tz + n.z * SLIDE_LIFT);
        Vec3 to = from.add(vx[i] * rem, vy[i] * rem, vz[i] * rem);
        BlockHitResult wall = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                CollisionContext.empty()));
        Vec3 end = to;
        if (wall.getType() != HitResult.Type.MISS) {
            Vec3 m = Vec3.atLowerCornerOf(wall.getDirection().getNormal());
            double d = vx[i] * m.x + vy[i] * m.y + vz[i] * m.z;
            vx[i] -= m.x * d;
            vy[i] -= m.y * d;
            vz[i] -= m.z * d;
            end = wall.getLocation().add(m.scale(SLIDE_LIFT));
        }
        tx = end.x;
        ty = end.y;
        tz = end.z;
        return vx[i] * vx[i] + vy[i] * vy[i] + vz[i] * vz[i] >= SLIDE_MIN * SLIDE_MIN;
    }

    /** Commit {@link #tx}, then drag + gravity; water douses, fire / lava lights a flammable parcel. */
    public void drift(Level level, int i) {
        x[i] = tx;
        y[i] = ty;
        z[i] = tz;
        BlockPos at = BlockPos.containing(tx, ty, tz);
        boolean wet = level.getFluidState(at).is(FluidTags.WATER);
        if (wet) {
            burning[i] = false;
        } else if (!burning[i] && payload[i] != null && payload[i].flammable() && lights(level.getBlockState(at))) {
            burning[i] = true;
        }
        SprayJet j = jet[i];
        float drag = wet ? j.waterDrag() : j.airDrag();
        vx[i] *= drag;
        vy[i] = vy[i] * drag - j.gravity();
        vz[i] *= drag;
    }

    /**
     * Parcel-parcel, after the tick's moves: a dousing parcel within {@code r_a + r_b} (cap {@link #MIX_CELL}) of a
     * burning one puts it out (flammable payload flies on unlit, else ends next step); a flammable unlit one catches.
     * @return parcels whose {@code burning} changed; valid until the next call
     */
    public IntArrayList mix() {
        mixed.clear();
        flames.clear();
        for (int i = 0; i < size; i++) {
            if (burning[i]) {
                flames.computeIfAbsent(cell(x[i], y[i], z[i]), k -> new IntArrayList()).add(i);
            }
        }
        if (flames.isEmpty()) {
            return mixed;
        }
        for (int j = 0; j < size; j++) {
            SprayPayload p = payload[j];
            boolean douses = p != null && p.douses();
            if (!douses && (p == null || !p.flammable() || burning[j])) {
                continue;
            }
            int cx = Mth.floor(x[j] / MIX_CELL), cy = Mth.floor(y[j] / MIX_CELL), cz = Mth.floor(z[j] / MIX_CELL);
            scan:
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        IntArrayList near = flames.get(BlockPos.asLong(cx + dx, cy + dy, cz + dz));
                        if (near == null) {
                            continue;
                        }
                        for (int k = 0; k < near.size(); k++) {
                            int i = near.getInt(k);
                            double reach = Math.min(radius(i) + radius(j), MIX_CELL);
                            double ex = x[i] - x[j], ey = y[i] - y[j], ez = z[i] - z[j];
                            if (!burning[i] || ex * ex + ey * ey + ez * ez > reach * reach) {
                                continue;
                            }
                            if (douses) {
                                burning[i] = false;
                                mixed.add(i);
                                if (payload[i] == null || !payload[i].flammable()) {
                                    age[i] = jet[i].maxAge();
                                }
                            } else {
                                burning[j] = true;
                                mixed.add(j);
                                break scan;
                            }
                        }
                    }
                }
            }
        }
        return mixed;
    }

    private static long cell(double px, double py, double pz) {
        return BlockPos.asLong(Mth.floor(px / MIX_CELL), Mth.floor(py / MIX_CELL), Mth.floor(pz / MIX_CELL));
    }

    static boolean lights(BlockState state) {
        return state.is(BlockTags.FIRE) || state.getFluidState().is(FluidTags.LAVA)
                || state.getBlock() instanceof CampfireBlock && state.getValue(CampfireBlock.LIT);
    }
}
