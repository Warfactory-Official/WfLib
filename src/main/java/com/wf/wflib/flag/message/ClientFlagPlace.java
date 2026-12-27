package com.wf.wflib.flag.message;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.flag.FlagItem;
import com.wf.wflib.flag.FlagPlacement;
import com.wf.wflib.flag.api.FlagContent;
import com.wf.wflib.flag.api.FlagRefusal;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.ChatFormatting;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Locale;

/**
 * Aim only: the server traces it again. {@code carrier}: entity id, or {@link #BLOCK}. {@code aspect}: picture
 * width / height, unknown to the server.
 */
public record ClientFlagPlace(boolean offHand, int carrier, Vec3 from, Vec3 to, float aspect) implements CustomPacketPayload {
    public static final int BLOCK = -1;
    public static final Type<ClientFlagPlace> TYPE = new Type<>(Ids.of(WFLib.MODID, "client_flag_place"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ClientFlagPlace> STREAM_CODEC = StreamCodec.of((buf, m) -> {
        buf.writeBoolean(m.offHand);
        buf.writeVarInt(m.carrier);
        buf.writeVec3(m.from);
        buf.writeVec3(m.to);
        buf.writeFloat(m.aspect);
    }, buf -> new ClientFlagPlace(buf.readBoolean(), buf.readVarInt(), buf.readVec3(), buf.readVec3(), buf.readFloat()));
    /** Server trails the client on a moving hull. */
    private static final double ORIGIN_SLACK = 3;
    private static final float WIDEST = 4;

    public static void handle(ClientFlagPlace message, IPayloadContext ctx) {
        ServerPlayer player = (ServerPlayer) ctx.player();
        ItemStack stack = player.getItemInHand(message.offHand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        Entity carrier = message.carrier == BLOCK ? null : player.level().getEntity(message.carrier);
        // Negated: NaN fails.
        if (!(stack.getItem() instanceof FlagItem) || !stack.has(FlagContent.FLAG_CHOICE.get()) || player.isSpectator()
                || carrier == null && message.carrier != BLOCK
                || !(message.from.distanceTo(player.getEyePosition()) <= ORIGIN_SLACK)
                || !(message.from.distanceTo(message.to) <= FlagPlacement.REACH + 0.1) || !Float.isFinite(message.aspect)) {
            return;
        }
        FlagRefusal refusal = FlagPlacement.place(player, stack, carrier, message.from, message.to,
                Mth.clamp(message.aspect, 1 / WIDEST, WIDEST));
        if (refusal != null && refusal != FlagRefusal.SILENT) {
            player.displayClientMessage(Component.translatable("flag_refused.wflib."
                    + refusal.name().toLowerCase(Locale.ROOT)).withStyle(ChatFormatting.RED), true);
        }
    }

    @Override
    public Type<ClientFlagPlace> type() {
        return TYPE;
    }
}
