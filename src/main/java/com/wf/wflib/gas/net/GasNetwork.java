package com.wf.wflib.gas.net;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class GasNetwork {
    private GasNetwork() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("gas-1");
        registrar.playToClient(GasCellsPacket.TYPE, GasCellsPacket.STREAM_CODEC, GasCellsPacket::handle);
        registrar.playToClient(GasCheckPacket.TYPE, GasCheckPacket.STREAM_CODEC, GasCheckPacket::handle);
        registrar.playToClient(GasEditsPacket.TYPE, GasEditsPacket.STREAM_CODEC, GasEditsPacket::handle);
    }
}
