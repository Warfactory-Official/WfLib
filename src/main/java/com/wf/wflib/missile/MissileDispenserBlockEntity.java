package com.wf.wflib.missile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import com.wf.wflib.platform.nbt.Nbt;

public class MissileDispenserBlockEntity extends BlockEntity implements MenuProvider {

    private UUID controlId;
    private LaunchConfig config;
    private boolean wasPowered;

    public MissileDispenserBlockEntity(BlockPos pos, BlockState state) {
        super(MissileSystem.MISSILE_DISPENSER_BE.get(), pos, state);
    }

    /** @return control id; generated + persisted on first call. */
    public UUID getControlId() {
        if (this.controlId == null) {
            this.controlId = UUID.randomUUID();
            this.setChanged();
        }
        return this.controlId;
    }

    @Nullable
    public LaunchConfig getConfig() {
        return this.config;
    }

    public void setConfig(LaunchConfig config) {
        this.config = config;
        this.setChanged();
        if (this.level != null && !this.level.isClientSide) {
            this.level.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    public void initPowered(boolean powered) {
        this.wasPowered = powered;
        this.setChanged();
    }

    public void onRedstone(boolean powered) {
        if (powered && !this.wasPowered) {
            this.fireStored();
        }
        if (powered != this.wasPowered) {
            this.wasPowered = powered;
            this.setChanged();
        }
    }

    public void fireStored() {
        if (this.config != null && this.level instanceof ServerLevel sl) {
            this.config.spawn(sl, this.worldPosition, this);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (this.controlId != null) {
            Nbt.putUUID(tag, "ControlId", this.controlId);
        }
        if (this.config != null) {
            CompoundTag c = new CompoundTag();
            this.config.save(c);
            tag.put("Config", c);
        }
        tag.putBoolean("WasPowered", this.wasPowered);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (Nbt.hasUUID(tag, "ControlId")) {
            this.controlId = Nbt.getUUID(tag, "ControlId");
        }
        this.config = Nbt.contains(tag, "Config") ? LaunchConfig.load(Nbt.getCompound(tag, "Config")) : null;
        this.wasPowered = Nbt.getBoolean(tag, "WasPowered");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        this.saveAdditional(tag, registries);
        return tag;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.wflib.missile_dispenser");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
        return new MissileDispenserMenu(id, inv,
                ContainerLevelAccess.create(this.level, this.worldPosition), this.worldPosition);
    }
}
