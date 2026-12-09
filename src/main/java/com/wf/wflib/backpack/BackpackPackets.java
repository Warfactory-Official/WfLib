package com.wf.wflib.backpack;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import com.wf.wflib.backpack.api.WornGear;
import com.wf.wflib.core.api.WFLib;

public final class BackpackPackets {
    private BackpackPackets() {
    }

    static final StreamCodec<ByteBuf, WornGear> GEAR = ByteBufCodecs.idMapper(i -> WornGear.values()[i], WornGear::ordinal);

    /** C2S: key {@code key.wflib.<gear>} / inventory lock button. */
    public record Action(Kind kind, WornGear gear) implements CustomPacketPayload {
        /** {@code WEAR}: held gear, {@code gear} ignored. */
        public enum Kind {
            WEAR, REMOVE, TOGGLE_LOCK
        }

        public static final Type<Action> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WFLib.MODID, "backpack_action"));
        public static final StreamCodec<ByteBuf, Action> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.idMapper(i -> Kind.values()[i], Kind::ordinal), Action::kind, GEAR, Action::gear,
                Action::new);

        @Override
        public Type<Action> type() {
            return TYPE;
        }

        void handle(IPayloadContext ctx) {
            ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer p) {
                    switch (kind) {
                        case WEAR -> BackpackServer.wearHeld(p);
                        case REMOVE -> BackpackServer.remove(p, gear);
                        case TOGGLE_LOCK -> BackpackServer.toggleLock(p, gear);
                    }
                }
            });
        }
    }

    /** S2C: entity's worn gear (trackers: without contents). */
    public record Worn(int entity, WornGear gear, ItemStack stack) implements CustomPacketPayload {
        public static final Type<Worn> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WFLib.MODID, "backpack_worn"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Worn> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Worn::entity, GEAR.cast(), Worn::gear, ItemStack.OPTIONAL_STREAM_CODEC,
                Worn::stack, Worn::new);

        @Override
        public Type<Worn> type() {
            return TYPE;
        }

        void handle(IPayloadContext ctx) {
            ctx.enqueueWork(() -> {
                if (ctx.player().level().getEntity(entity) instanceof LivingEntity e) {
                    e.setData(gear.worn, stack);
                }
            });
        }
    }
}
