package com.wf.wflib.build.plan;

import com.wf.wflib.build.api.BlueprintLimits;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;

import java.util.List;

/**
 * Opens or refreshes the blueprint screen.
 *
 * @param bill most first, cut to what the screen shows
 * @param kinds of item in the whole bill
 * @param code for the clipboard; empty = none
 */
public record BlueprintViewPacket(InteractionHand hand, Component message, List<Material> bill, int kinds, byte[] code)
        implements CustomPacketPayload {

    public record Material(Item item, int count) {
        static final StreamCodec<RegistryFriendlyByteBuf, Material> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.registry(Registries.ITEM), Material::item, ByteBufCodecs.VAR_INT, Material::count, Material::new);
    }

    public static final Type<BlueprintViewPacket> TYPE = new Type<>(Ids.of(WFLib.MODID, "blueprint_view"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BlueprintViewPacket> STREAM_CODEC = StreamCodec.composite(
            NeoForgeStreamCodecs.enumCodec(InteractionHand.class), BlueprintViewPacket::hand,
            ComponentSerialization.STREAM_CODEC, BlueprintViewPacket::message,
            Material.STREAM_CODEC.apply(ByteBufCodecs.list()), BlueprintViewPacket::bill,
            ByteBufCodecs.VAR_INT, BlueprintViewPacket::kinds,
            ByteBufCodecs.byteArray(BlueprintLimits.CEILING.bytes()), BlueprintViewPacket::code,
            BlueprintViewPacket::new);

    @Override
    public Type<BlueprintViewPacket> type() {
        return TYPE;
    }
}
