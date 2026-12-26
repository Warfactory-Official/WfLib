package com.wf.wflib.drone.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

class DroneStatusTest {
    @Test
    void aNearbyPadSurvivesTheWire() {
        var codec = DroneStatus.STREAM_CODEC;
        DroneStatus sent = new DroneStatus(List.of(),
                Optional.of(new DroneStatus.Pad(new BlockPos(5, -59, 5), 12, List.of("deliver", "survey"))));
        FriendlyByteBuf wire = new FriendlyByteBuf(Unpooled.buffer());
        codec.encode(wire, sent);
        assertEquals(sent, codec.decode(wire));
    }
}
