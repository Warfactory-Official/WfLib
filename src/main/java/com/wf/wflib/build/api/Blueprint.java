package com.wf.wflib.build.api;

import com.wf.wflib.build.Placement;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Decoded form of whatever {@link BlueprintFormat} read it; {@code palette[0]} always air.
 *
 * @param blockEntities count only, never placed: chest contents would duplicate items.
 * @param unresolved palette entries for blocks this server lacks; load as air.
 * @param settings {@link BlockSettings} text by cell, as read: {@link #turned} moves it, its reader turns it.
 */
public record Blueprint(String name, Vec3i size, List<BlockState> palette, int[] cells,
                        int blockEntities, int unresolved, Int2ObjectMap<String> settings) {

    public static final int MAX_VOLUME = 256 * 256 * 256;
    public static final int MAX_PALETTE = 4096;

    public Blueprint(String name, Vec3i size, List<BlockState> palette, int[] cells, int blockEntities, int unresolved) {
        this(name, size, palette, cells, blockEntities, unresolved, Int2ObjectMaps.emptyMap());
    }

    public Blueprint {
        if (size.getX() <= 0 || size.getY() <= 0 || size.getZ() <= 0) {
            throw new IllegalArgumentException("blueprint size must be positive, got " + size);
        }
        long volume = (long) size.getX() * size.getY() * size.getZ();
        if (volume != cells.length) {
            throw new IllegalArgumentException("blueprint " + size + " needs " + volume
                    + " cells, got " + cells.length);
        }
        if (palette.isEmpty() || !palette.get(0).isAir()) {
            throw new IllegalArgumentException("blueprint palette index 0 must be air");
        }
        palette = palette.stream().map(Placement::plain).toList();
    }

    public static Vec3i turned(Vec3i size, Rotation turn) {
        return turn.ordinal() % 2 == 0 ? size : new Vec3i(size.getZ(), size.getY(), size.getX());
    }

    /** Seen from above, clockwise; its lowest corner stays the origin. */
    public Blueprint turned(Rotation turn) {
        if (turn == Rotation.NONE) {
            return this;
        }
        Vec3i to = turned(this.size, turn);
        int lastX = this.size.getX() - 1;
        int lastZ = this.size.getZ() - 1;
        int[] out = new int[this.cells.length];
        Int2ObjectMap<String> kept = new Int2ObjectOpenHashMap<>(this.settings.size());
        int at = 0;
        for (int y = 0; y < this.size.getY(); y++) {
            for (int z = 0; z <= lastZ; z++) {
                for (int x = 0; x <= lastX; x++) {
                    int nx = switch (turn) {
                        case CLOCKWISE_90 -> lastZ - z;
                        case CLOCKWISE_180 -> lastX - x;
                        default -> z;
                    };
                    int nz = switch (turn) {
                        case CLOCKWISE_90 -> x;
                        case CLOCKWISE_180 -> lastZ - z;
                        default -> lastX - x;
                    };
                    int there = (y * to.getZ() + nz) * to.getX() + nx;
                    if (!this.settings.isEmpty() && this.settings.containsKey(at)) {
                        kept.put(there, this.settings.get(at));
                    }
                    out[there] = this.cells[at++];
                }
            }
        }
        return new Blueprint(this.name, to, this.palette.stream().map(state -> state.rotate(turn)).toList(), out,
                this.blockEntities, this.unresolved, kept);
    }

    /** Y-major, then Z, then X: Litematica's own order, so the commonest loader needs no reshuffling. */
    public int index(int x, int y, int z) {
        return (y * this.size.getZ() + z) * this.size.getX() + x;
    }

    public boolean contains(int x, int y, int z) {
        return x >= 0 && y >= 0 && z >= 0
                && x < this.size.getX() && y < this.size.getY() && z < this.size.getZ();
    }

    public BlockState at(int x, int y, int z) {
        if (!this.contains(x, y, z)) {
            return Blocks.AIR.defaultBlockState();
        }
        return this.palette.get(this.cells[this.index(x, y, z)]);
    }

    public int volume() {
        return this.cells.length;
    }

    public int blocks() {
        int count = 0;
        for (int cell : this.cells) {
            if (cell != 0) {
                count++;
            }
        }
        return count;
    }
}
