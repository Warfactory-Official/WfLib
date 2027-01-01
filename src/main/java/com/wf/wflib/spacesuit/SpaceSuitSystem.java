package com.wf.wflib.spacesuit;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.core.api.WFSystem;
import com.wf.wflib.spacesuit.client.SuitHud;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.util.ExtraCodecs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.Set;

/** Space suits: air, leaks, thruster fuel. The suits are other mods', the places without air the space mod's. */
public final class SpaceSuitSystem implements WFSystem {
    @Override
    public String id() {
        return "spacesuit";
    }

    @Override
    public Set<String> requires() {
        return Set.of("armor");
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        DeferredRegister<DataComponentType<?>> components = DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, WFLib.MODID);
        for (String used : new String[]{"suit_air_used", "suit_fuel_used"}) {
            components.register(used, () -> DataComponentType.<Integer>builder()
                    .persistent(ExtraCodecs.NON_NEGATIVE_INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
        }
        components.register(modBus);
        modBus.addListener(RegisterPayloadHandlersEvent.class, e -> e.registrar("1")
                .playToServer(SuitBurnPacket.TYPE, SuitBurnPacket.STREAM_CODEC, SuitBurnPacket::handle));
        NeoForge.EVENT_BUS.addListener(PlayerTickEvent.Post.class, SuitLife::onTick);
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, SuitLife::onLogout);
    }

    @Override
    public void registerClient(IEventBus modBus) {
        SuitHud.register(modBus);
    }
}
