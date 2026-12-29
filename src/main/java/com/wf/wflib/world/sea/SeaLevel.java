package com.wf.wflib.world.sea;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.world.Levels;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** The overworld's sea level on both sides: 1.21.1 answers {@link #STOCK} whatever the generator says. */
public final class SeaLevel {

    public static final int STOCK = 63;
    /** Vanilla height (y80) above the sea where biomes start to cool. */
    private static final int COOLING = 17;

    private static volatile int overworld = STOCK;

    private SeaLevel() {}

    public static int overworld() {
        return overworld;
    }

    public static int coolingStart() {
        return overworld + COOLING;
    }

    public static void reset() {
        overworld = STOCK;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("sea-1").optional().playToClient(Packet.TYPE, Packet.CODEC,
                (p, c) -> c.enqueueWork(() -> overworld = p.level));
    }

    /** Before the first chunk generates. */
    public static void onServerAboutToStart(ServerAboutToStartEvent event) {
        overworld = Levels.overworldStem(event.getServer().registryAccess()).generator()
                instanceof NoiseBasedChunkGenerator noise ? noise.getSeaLevel() : STOCK;
    }

    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.connection.hasChannel(Packet.TYPE)) {
            PacketDistributor.sendToPlayer(player, new Packet(overworld));
        }
    }

    public record Packet(int level) implements CustomPacketPayload {

        public static final Type<Packet> TYPE = new Type<>(Ids.of(WFLib.MODID, "sea_level"));
        public static final StreamCodec<FriendlyByteBuf, Packet> CODEC =
                StreamCodec.of((b, p) -> b.writeInt(p.level), b -> new Packet(b.readInt()));

        @Override
        public Type<Packet> type() {
            return TYPE;
        }
    }
}
