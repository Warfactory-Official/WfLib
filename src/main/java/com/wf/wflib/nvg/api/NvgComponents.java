package com.wf.wflib.nvg.api;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Unit;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import com.wf.wflib.core.api.WFLib;

public final class NvgComponents {
    public static final DeferredRegister<DataComponentType<?>> COMPONENTS =
            DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, WFLib.MODID);

    /** On the NVG stack, worn or mounted. Absent = {@link NvgState#UP}. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<NvgState>> STATE =
            COMPONENTS.register("nvg_state", () -> DataComponentType.<NvgState>builder()
                    .persistent(NvgState.CODEC)
                    .networkSynchronized(NvgState.STREAM_CODEC)
                    .build());

    /** On a helmet: the mounted NVG, full stack. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemContainerContents>> MOUNT =
            COMPONENTS.register("nvg_mount", () -> DataComponentType.<ItemContainerContents>builder()
                    .persistent(ItemContainerContents.CODEC)
                    .networkSynchronized(ItemContainerContents.STREAM_CODEC)
                    .build());

    /** On the NVG stack: the battery, as inserted. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ItemContainerContents>> BATTERY =
            COMPONENTS.register("nvg_battery", () -> DataComponentType.<ItemContainerContents>builder()
                    .persistent(ItemContainerContents.CODEC)
                    .networkSynchronized(ItemContainerContents.STREAM_CODEC)
                    .build());

    /** On the NVG stack: tubes and illuminator have power. Maintained by the server while worn. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Unit>> POWERED =
            COMPONENTS.register("nvg_powered", () -> DataComponentType.<Unit>builder()
                    .persistent(Unit.CODEC)
                    .networkSynchronized(StreamCodec.unit(Unit.INSTANCE))
                    .build());

    private NvgComponents() {
    }

    public static void register(IEventBus bus) {
        COMPONENTS.register(bus);
    }
}
