package com.wf.wflib.colony;

import com.wf.wflib.colony.api.ColonyContent;
import com.wf.wflib.colony.api.GlyphidCastes;
import com.wf.wflib.platform.block.BlockEntities;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.nbt.Nbt;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class GlyphidClutchBlockEntity extends BlockEntity {
    private volatile ResourceLocation caste = GlyphidCastes.FALLBACK;

    public GlyphidClutchBlockEntity(BlockPos pos, BlockState state) {
        super(ColonyContent.GLYPHID_CLUTCH_BE.get(), pos, state);
    }

    public ResourceLocation caste() {
        return caste;
    }

    void setCaste(ResourceLocation caste) {
        this.caste = caste;
        setChanged();
        redraw();
    }

    private void redraw() {
        if (level != null) {
            level.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return BlockEntities.packet(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = Nbt.tag();
        saveAdditional(tag, registries);
        return tag;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("caste", caste.toString());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        ResourceLocation read = Ids.tryParse(Nbt.getString(tag, "caste"));
        caste = read == null ? GlyphidCastes.FALLBACK : read;
        if (level != null && level.isClientSide) {
            redraw();
        }
    }
}
