package com.wf.wflib.recon.api;

import com.wf.wflib.core.api.ChunkTicketOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import com.wf.wflib.platform.nbt.Nbt;

public abstract class OrbitalNodeBlockEntity extends BlockEntity implements ReconBound, NamedNode {

    private static final int RESOLVE_INTERVAL = 100;

    @Nullable
    private UUID bound;
    private long netId;
    private int resolveIn;
    private String name = "";
    @Nullable
    private volatile GridNode node;

    protected OrbitalNodeBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    protected abstract String nodeLabel();

    protected boolean jams() {
        return false;
    }

    protected boolean nodeActive() {
        return true;
    }

    public void serverTick() {
        if (!(this.level instanceof ServerLevel sl)) {
            return;
        }
        if (--this.resolveIn <= 0) {
            long fallback = ReconNet.netId(ReconOwners.owningAt(sl, this.worldPosition));
            long resolved = this.bound != null ? SourceIds.of(this.bound)
                    : HubIndex.netFor(sl, this.worldPosition, ReconConfig.get().stationRange() * ReconConfig.get().maxHops(), fallback);
            if (resolved != this.netId) {
                ReconNet.unregisterNode(sl, this.worldPosition, this.netId);
                this.netId = resolved;
            }
            this.resolveIn = RESOLVE_INTERVAL;
        }
        if (nodeActive()) {
            GridNode held = ReconNet.touchNode(sl, this.node, this.worldPosition, netId(),
                    ReconConfig.get().stationRange(), ReconConfig.get().stationMast(), false,
                    this.name.isEmpty() ? nodeLabel() : this.name);
            if (held != null) {
                this.node = held;
                held.setJamming(jams());
            } else {
                ChunkTicketOps.run(sl, this::enlist);
            }
        } else if (this.node != null) {
            this.node = null;
            ReconNet.unregisterNode(sl, this.worldPosition, netId());
        }
    }

    private void enlist() {
        if (!this.isRemoved() && this.level instanceof ServerLevel sl && nodeActive()) {
            this.node = ReconNet.registerNode(sl, this.worldPosition, netId(),
                    ReconConfig.get().stationRange(), ReconConfig.get().stationMast(), false,
                    this.name.isEmpty() ? nodeLabel() : this.name);
        }
    }

    @Override
    public void rename(String name) {
        this.name = name;
        this.setChanged();
    }

    @Override
    public long netId() {
        return this.netId;
    }

    @Nullable
    @Override
    public UUID boundNet() {
        return this.bound;
    }

    @Override
    public void bindNet(@Nullable UUID id) {
        if (this.level instanceof ServerLevel sl) {
            ReconNet.unregisterNode(sl, this.worldPosition, netId());
        }
        this.bound = id;
        this.resolveIn = 0;
        this.setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (this.bound != null) {
            Nbt.putUUID(tag, "BoundNet", this.bound);
        }
        if (!this.name.isEmpty()) {
            tag.putString("Name", this.name);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        this.bound = Nbt.hasUUID(tag, "BoundNet") ? Nbt.getUUID(tag, "BoundNet") : null;
        this.name = Nbt.getString(tag, "Name");
        this.resolveIn = 0;
    }

    @Override
    public void setRemoved() {
        if (this.level instanceof ServerLevel sl) {
            ReconNet.unregisterNode(sl, this.worldPosition, netId());
        }
        super.setRemoved();
    }
}
