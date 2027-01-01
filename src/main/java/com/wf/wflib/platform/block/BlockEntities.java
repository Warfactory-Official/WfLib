package com.wf.wflib.platform.block;

import com.wf.wflib.platform.threading.RegionOwned;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class BlockEntities {
    private BlockEntities() {
    }

    /** Carries {@code getUpdateTag}. */
    @RegionOwned
    public static Packet<ClientGamePacketListener> packet(BlockEntity be) {
        return ClientboundBlockEntityDataPacket.create(be);
    }
}
