package com.wf.wflib.colony.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.Event;
import org.jetbrains.annotations.Nullable;

/**
 * {@code NeoForge.EVENT_BUS}, one bug about to be spawned for a colony, before a place is found for it: may fire again
 * for the same bug if none is. Fired on the thread that ticks {@link #pos()} (a region worker under region threading).
 * Cancelled: {@link Source#GARRISON} spends nothing and the chamber tries again next interval; {@link Source#WARBAND}
 * drops the bug from the band; {@link Source#API} skips it.
 */
public final class ColonySpawnEvent extends Event {

    public enum Source {
        GARRISON, WARBAND, API,
        /** No colony: an egg nobody kept cold. */
        EGG
    }

    private final ServerLevel level;
    private final @Nullable Colony colony;
    private final Source source;
    private final BlockPos pos;
    private GlyphidCaste caste;

    public ColonySpawnEvent(ServerLevel level, @Nullable Colony colony, Source source, BlockPos pos, GlyphidCaste caste) {
        this.level = level;
        this.colony = colony;
        this.source = source;
        this.pos = pos;
        this.caste = caste;
    }

    private boolean cancelled;

    public boolean isCancelled() {
        return cancelled;
    }

    public void cancel() {
        cancelled = true;
    }

    public ServerLevel level() {
        return level;
    }

    /** Null: a warband whose home nest is gone. */
    public @Nullable Colony colony() {
        return colony;
    }

    public Source source() {
        return source;
    }

    /** Chamber, warband position or requested position. */
    public BlockPos pos() {
        return pos;
    }

    public GlyphidCaste caste() {
        return caste;
    }

    public void setCaste(GlyphidCaste caste) {
        this.caste = java.util.Objects.requireNonNull(caste);
    }
}
