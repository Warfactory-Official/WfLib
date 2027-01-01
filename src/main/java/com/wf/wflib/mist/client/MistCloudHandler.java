package com.wf.wflib.mist.client;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.fx.api.FlywheelEffectManager;
import com.wf.wflib.particle.api.client.ParticleSprites;
import com.wf.wflib.gas.api.ClientGas;
import com.wf.wflib.gas.api.GasLook;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Turns synced gas cells into cloud effects: volumes, or sprites where volumes are off. */
@EventBusSubscriber(modid = WFLib.MODID, value = Dist.CLIENT)
public final class MistCloudHandler {

    private static final int REBUILD_INTERVAL = 4;
    private static final int PARTICLE_INTERVAL = 20;

    /** section -> gas -> shape. */
    private static final Long2ObjectOpenHashMap<Int2ObjectOpenHashMap<GasVolumeCluster>> SHAPES =
            new Long2ObjectOpenHashMap<>();
    private static int ticks;

    private MistCloudHandler() {
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || ++ticks % REBUILD_INTERVAL != 0) {
            return;
        }
        boolean visible = ClientGas.visible();
        for (LongIterator dirty = ClientGas.dirty().iterator(); dirty.hasNext(); ) {
            long section = dirty.nextLong();
            dirty.remove();
            rebuild(level, section, visible);
        }
        if (ticks % PARTICLE_INTERVAL == 0 && !FlywheelEffectManager.isAvailable(level)
                && ParticleSprites.MIST.get() != null) {
            SHAPES.values().forEach(gases -> gases.values().forEach(shape -> MistClientFX.spawn(level, shape)));
        }
    }

    private static void rebuild(ClientLevel level, long key, boolean visible) {
        int sx = SectionPos.x(key);
        int sy = SectionPos.y(key);
        int sz = SectionPos.z(key);
        short[] cells = visible ? ClientGas.section(sx, sy, sz) : null;
        Int2ObjectOpenHashMap<boolean[]> masks = new Int2ObjectOpenHashMap<>();
        Int2ObjectOpenHashMap<int[]> totals = new Int2ObjectOpenHashMap<>();
        if (cells != null) {
            for (int i = 0; i < cells.length; i++) {
                if (cells[i] == 0) {
                    continue;
                }
                int gas = cells[i] >> 4;
                masks.computeIfAbsent(gas, k -> new boolean[4096])[i] = true;
                int[] total = totals.computeIfAbsent(gas, k -> new int[2]);
                total[0] += cells[i] & 15;
                total[1]++;
            }
        }

        Int2ObjectOpenHashMap<GasVolumeCluster> shapes = SHAPES.computeIfAbsent(key, k -> new Int2ObjectOpenHashMap<>());
        for (var it = shapes.int2ObjectEntrySet().iterator(); it.hasNext(); ) {
            var entry = it.next();
            if (!masks.containsKey(entry.getIntKey())) {
                entry.getValue().release();
                it.remove();
            }
        }
        for (Int2ObjectMap.Entry<boolean[]> entry : masks.int2ObjectEntrySet()) {
            GasLook look = ClientGas.look(entry.getIntKey());
            if (look == null) {
                continue;
            }
            double[] boxes = merge(entry.getValue(), sx << 4, sy << 4, sz << 4);
            int[] total = totals.get(entry.getIntKey());
            float density = Mth.clamp((float) total[0] / (total[1] * 15) * 2 * look.opacity()
                    * ClientGas.opacityScale(), 0.2F, 1F);
            GasVolumeCluster shape = shapes.get(entry.getIntKey());
            if (shape != null) {
                shape.set(boxes, bounds(boxes), density);
                continue;
            }
            int rgb = (int) (look.red() * 255) << 16 | (int) (look.green() * 255) << 8 | (int) (look.blue() * 255);
            shape = new GasVolumeCluster(level, rgb, boxes, bounds(boxes), density);
            shapes.put(entry.getIntKey(), shape);
            if (FlywheelEffectManager.isAvailable(level)) {
                FlywheelEffectManager.spawn(MistClientConfig.volumetricGas() ? shape : new InstancedMistEffect(shape));
            }
        }
        if (shapes.isEmpty()) {
            SHAPES.remove(key);
        }
    }

    /** Greedy x, then z, then y runs; clears {@code mask}. */
    private static double[] merge(boolean[] mask, int ox, int oy, int oz) {
        List<double[]> boxes = new ArrayList<>();
        for (int start = 0; start < 4096; start++) {
            if (!mask[start]) {
                continue;
            }
            int x = start & 15, z = start >> 4 & 15, y = start >> 8;
            int x1 = x + 1;
            while (x1 < 16 && mask[y << 8 | z << 4 | x1]) {
                x1++;
            }
            int z1 = z + 1;
            while (z1 < 16 && filled(mask, x, x1, y, z1)) {
                z1++;
            }
            int y1 = y + 1;
            grow:
            while (y1 < 16) {
                for (int zz = z; zz < z1; zz++) {
                    if (!filled(mask, x, x1, y1, zz)) {
                        break grow;
                    }
                }
                y1++;
            }
            for (int yy = y; yy < y1; yy++) {
                for (int zz = z; zz < z1; zz++) {
                    for (int xx = x; xx < x1; xx++) {
                        mask[yy << 8 | zz << 4 | xx] = false;
                    }
                }
            }
            boxes.add(new double[]{ox + x, oy + y, oz + z, ox + x1, oy + y1, oz + z1});
        }
        double[] flat = new double[boxes.size() * 6];
        for (int i = 0; i < boxes.size(); i++) {
            System.arraycopy(boxes.get(i), 0, flat, i * 6, 6);
        }
        return flat;
    }

    private static boolean filled(boolean[] mask, int x0, int x1, int y, int z) {
        for (int x = x0; x < x1; x++) {
            if (!mask[y << 8 | z << 4 | x]) {
                return false;
            }
        }
        return true;
    }

    private static AABB bounds(double[] boxes) {
        AABB bounds = new AABB(boxes[0], boxes[1], boxes[2], boxes[3], boxes[4], boxes[5]);
        for (int i = 6; i < boxes.length; i += 6) {
            bounds = bounds.minmax(new AABB(boxes[i], boxes[i + 1], boxes[i + 2], boxes[i + 3], boxes[i + 4],
                    boxes[i + 5]));
        }
        return bounds;
    }

    /**
     * Null => none. Gap: overlapping shapes => only first becomes fog.
     */
    @Nullable
    static GasVolumeCluster shapeContaining(Vec3 at) {
        var gases = SHAPES.get(SectionPos.asLong(Mth.floor(at.x) >> 4, Mth.floor(at.y) >> 4, Mth.floor(at.z) >> 4));
        if (gases != null) {
            for (GasVolumeCluster shape : gases.values()) {
                if (shape.contains(at)) {
                    return shape;
                }
            }
        }
        return null;
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            SHAPES.clear();
        }
    }
}
