package com.wf.wflib.explosion.nuke.util;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

public final class SectionSnapshot {
    private final LevelChunk chunk;
    private final LevelChunkSection[] original;
    private final long[] generations;
    private final long observed;
    public final LevelChunkSection[] sections;
    private long changed;

    private SectionSnapshot(LevelChunk chunk, long observed) {
        this.chunk = chunk;
        this.observed = observed;
        LevelChunkSection[] live = chunk.getSections();
        this.original = new LevelChunkSection[live.length];
        this.generations = new long[live.length];
        this.sections = new LevelChunkSection[live.length];
        for (long mask = observed; mask != 0; mask &= mask - 1) {
            int index = Long.numberOfTrailingZeros(mask);
            LevelChunkSection source = live[index];
            original[index] = source;
            generations[index] = ((GenerationSection) source).wflib$generation();
            sections[index] = copy(source);
        }
    }

    /** 1.21.1 has no {@code LevelChunkSection.copy}; biomes shared, live writers replace rather than mutate them. */
    static LevelChunkSection copy(LevelChunkSection source) {
        return new LevelChunkSection(source.getStates().copy(), source.getBiomes());
    }

    public static SectionSnapshot capture(LevelChunk chunk, long observed) {
        int length = chunk.getSections().length;
        long available = length >= Long.SIZE ? -1 : (1L << length) - 1;
        return new SectionSnapshot(chunk, observed & available);
    }

    public void changed(int index) {
        changed |= 1L << index;
    }

    public LevelChunk chunk() {
        return chunk;
    }

    public boolean publish() {
        ServerLevel level = (ServerLevel) chunk.getLevel();
        if (NukeChunks.liveChunkNow(level, chunk.getPos().toLong()) != chunk) return false;
        LevelChunkSection[] live = chunk.getSections();
        for (long mask = observed; mask != 0; mask &= mask - 1) {
            int index = Long.numberOfTrailingZeros(mask);
            if (live[index] != original[index]
                    || ((GenerationSection) live[index]).wflib$generation() != generations[index]) {
                return false;
            }
        }
        for (long mask = changed; mask != 0; mask &= mask - 1) {
            int index = Long.numberOfTrailingZeros(mask);
            if (!NukeChunks.casSectionAt(original[index], sections[index], live, index)) {
                throw new IllegalStateException("Section " + index + " of " + chunk.getPos() + " replaced mid-publish");
            }
        }
        // TODO: Lithium section change listener not handed to the replacement (NTM-next LithiumSectionCompat).
        if (changed != 0) chunk.setUnsaved(true);
        return true;
    }
}
