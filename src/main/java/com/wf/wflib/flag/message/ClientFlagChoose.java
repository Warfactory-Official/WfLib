package com.wf.wflib.flag.message;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.flag.api.FlagContent;
import com.wf.wflib.flag.api.FlagChoice;
import com.wf.wflib.flag.api.FlagImage;
import com.wf.wflib.flag.FlagItem;
import com.wf.wflib.flag.FlagRules;
import com.wf.wflib.flag.ServerFlags;
import com.wf.wflib.compat.api.WarforgeCompat;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Picture for the held flag item. */
public record ClientFlagChoose(boolean offHand, FlagChoice choice) implements CustomPacketPayload {
    public static final Type<ClientFlagChoose> TYPE = new Type<>(Ids.of(WFLib.MODID, "client_flag_choose"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ClientFlagChoose> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, ClientFlagChoose::offHand, FlagChoice.STREAM_CODEC, ClientFlagChoose::choice,
            ClientFlagChoose::new);

    public static void handle(ClientFlagChoose message, IPayloadContext ctx) {
        ItemStack stack = ctx.player().getItemInHand(message.offHand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        if (!(stack.getItem() instanceof FlagItem)) {
            return;
        }
        FlagChoice held = stack.get(FlagContent.FLAG_CHOICE.get());
        FlagImage image = message.choice.image();
        if (!FlagRules.mayChoose(WarforgeCompat.factionFlagsOnly(), WarforgeCompat.factionOfPlayer(ctx.player().getUUID()),
                held == null ? null : held.image(), stack.has(FlagContent.TAKEN_FLAG.get()), image, ServerFlags::offers)) {
            return;
        }
        if (held != null && !held.image().equals(image)) {
            stack.set(FlagContent.TAKEN_FLAG.get(), null);
        }
        stack.set(FlagContent.FLAG_CHOICE.get(), message.choice);
    }

    @Override
    public Type<ClientFlagChoose> type() {
        return TYPE;
    }
}
