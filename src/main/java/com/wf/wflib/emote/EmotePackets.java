package com.wf.wflib.emote;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.emote.client.EmoteClient;
import com.wf.wflib.platform.ids.Ids;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.Optional;

public final class EmotePackets {
    private EmotePackets() {
    }

    static void register(PayloadRegistrar registrar) {
        registrar.playToClient(Reset.TYPE, Reset.STREAM_CODEC, (message, ctx) -> EmoteClient.reset());
        registrar.playToClient(Offer.TYPE, Offer.STREAM_CODEC, (message, ctx) -> EmoteClient.offer(message));
        registrar.playToClient(State.TYPE, State.STREAM_CODEC, (message, ctx) -> EmoteClient.state(message));
        registrar.playToServer(Ask.TYPE, Ask.STREAM_CODEC, Ask::handle);
    }

    /** The {@link Offer}s that follow replace everything offered before. */
    record Reset() implements CustomPacketPayload {
        static final Type<Reset> TYPE = new Type<>(Ids.of(WFLib.MODID, "emote_reset"));
        static final StreamCodec<RegistryFriendlyByteBuf, Reset> STREAM_CODEC = StreamCodec.unit(new Reset());

        @Override
        public Type<Reset> type() {
            return TYPE;
        }
    }

    public record Offer(ResourceLocation id, String name, ResourceLocation icon, int fadeIn, int fadeOut, boolean locked,
                        byte[] glb) implements CustomPacketPayload {
        static final Type<Offer> TYPE = new Type<>(Ids.of(WFLib.MODID, "emote_offer"));
        private static final StreamCodec<ByteBuf, byte[]> GLB = ByteBufCodecs.byteArray(Emote.MAX_BYTES);
        static final StreamCodec<RegistryFriendlyByteBuf, Offer> STREAM_CODEC = StreamCodec.of(
                (buf, offer) -> {
                    buf.writeResourceLocation(offer.id);
                    buf.writeUtf(offer.name);
                    buf.writeResourceLocation(offer.icon);
                    buf.writeVarInt(offer.fadeIn);
                    buf.writeVarInt(offer.fadeOut);
                    ByteBufCodecs.BOOL.encode(buf, offer.locked);
                    GLB.encode(buf, offer.glb);
                },
                buf -> new Offer(buf.readResourceLocation(), buf.readUtf(), buf.readResourceLocation(), buf.readVarInt(),
                        buf.readVarInt(), ByteBufCodecs.BOOL.decode(buf), GLB.decode(buf)));

        @Override
        public Type<Offer> type() {
            return TYPE;
        }
    }

    /** What a player plays now; empty: nothing. */
    public record State(int entity, Optional<ResourceLocation> emote, int age) implements CustomPacketPayload {
        static final Type<State> TYPE = new Type<>(Ids.of(WFLib.MODID, "emote_state"));
        static final StreamCodec<RegistryFriendlyByteBuf, State> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, State::entity, ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), State::emote,
                ByteBufCodecs.VAR_INT, State::age, State::new);

        @Override
        public Type<State> type() {
            return TYPE;
        }
    }

    /** Empty: stop. */
    public record Ask(Optional<ResourceLocation> emote) implements CustomPacketPayload {
        static final Type<Ask> TYPE = new Type<>(Ids.of(WFLib.MODID, "emote_ask"));
        static final StreamCodec<RegistryFriendlyByteBuf, Ask> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), Ask::emote, Ask::new);

        static void handle(Ask message, IPayloadContext ctx) {
            ServerPlayer player = (ServerPlayer) ctx.player();
            message.emote.ifPresentOrElse(id -> ServerEmotes.ask(player, id), () -> ServerEmotes.stop(player));
        }

        @Override
        public Type<Ask> type() {
            return TYPE;
        }
    }
}
