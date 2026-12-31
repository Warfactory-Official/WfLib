package com.wf.wflib.platform.item;

import com.mojang.serialization.Codec;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.threading.AnyThread;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jetbrains.annotations.Nullable;

/** One saved and synced value on a stack. Immutable values with {@code equals}: they decide whether stacks merge. */
@AnyThread
public final class StackData<T> {
    private final String namespace, path;
    private final Codec<T> codec;
    private final DeferredHolder<DataComponentType<?>, DataComponentType<T>> type;

    public StackData(String namespace, String path, Codec<T> codec) {
        this.namespace = namespace;
        this.path = path;
        this.codec = codec;
        this.type = DeferredHolder.create(Registries.DATA_COMPONENT_TYPE, Ids.of(namespace, path));
    }

    public void register(IEventBus modBus) {
        DeferredRegister<DataComponentType<?>> register = DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, namespace);
        register.register(path, () -> DataComponentType.<T>builder().persistent(codec)
                .networkSynchronized(ByteBufCodecs.fromCodecWithRegistries(codec)).build());
        register.register(modBus);
    }

    public @Nullable T get(ItemStack stack) {
        return stack.get(type.get());
    }

    public void set(ItemStack stack, T value) {
        stack.set(type.get(), value);
    }
}
