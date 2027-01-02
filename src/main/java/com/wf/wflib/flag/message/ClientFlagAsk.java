package com.wf.wflib.flag.message;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.compat.api.WarforgeCompat;
import com.wf.wflib.flag.api.FlagRefusal;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.world.Actors;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Optional;
import java.util.UUID;

/** Picker wanted: factions are server knowledge. */
public record ClientFlagAsk(boolean offHand) implements CustomPacketPayload {
    public static final Type<ClientFlagAsk> TYPE = new Type<>(Ids.of(WFLib.MODID, "client_flag_ask"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ClientFlagAsk> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.BOOL, ClientFlagAsk::offHand, ClientFlagAsk::new);

    public static void handle(ClientFlagAsk message, IPayloadContext ctx) {
        UUID faction = WarforgeCompat.factionOfPlayer(ctx.player().getUUID());
        boolean locked = WarforgeCompat.factionFlagsOnly();
        if (locked && faction == null) {
            Actors.hint(ctx.player(), FlagRefusal.NO_FACTION.message());
            return;
        }
        ctx.reply(new ServerFlagPicker(message.offHand, locked, Optional.ofNullable(faction).map(id ->
                new ServerFlagPicker.Own(id, String.valueOf(WarforgeCompat.factionName(id)), WarforgeCompat.factionFlag(id)))));
    }

    @Override
    public Type<ClientFlagAsk> type() {
        return TYPE;
    }
}
