package com.wf.wflib.grenade.api;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.nbt.Nbt;

/**
 * Hand-charge behaviour carried by a thrown grenade.
 *
 * @param fuseTicks  from spoon release
 * @param bounce     normal restitution 0..1
 * @param sticky     first contact attaches
 * @param impact     first contact detonates
 * @param size       warhead blast size; {@code <= 0} = warhead default
 * @param fragments  frag rays; {@code <= 0} = warhead default
 * @param throwSpeed blocks/tick at release
 */
public record ChargeSpec(ResourceLocation warhead, int fuseTicks, float bounce, boolean sticky, boolean impact,
                         float size, int fragments, float throwSpeed) {

    public void write(RegistryFriendlyByteBuf buf) {
        buf.writeResourceLocation(warhead);
        buf.writeVarInt(fuseTicks);
        buf.writeFloat(bounce);
        buf.writeBoolean(sticky);
        buf.writeBoolean(impact);
        buf.writeFloat(size);
        buf.writeVarInt(fragments);
        buf.writeFloat(throwSpeed);
    }

    public static ChargeSpec read(RegistryFriendlyByteBuf buf) {
        return new ChargeSpec(buf.readResourceLocation(), buf.readVarInt(), buf.readFloat(), buf.readBoolean(),
                buf.readBoolean(), buf.readFloat(), buf.readVarInt(), buf.readFloat());
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("warhead", warhead.toString());
        tag.putInt("fuse", fuseTicks);
        tag.putFloat("bounce", bounce);
        tag.putBoolean("sticky", sticky);
        tag.putBoolean("impact", impact);
        tag.putFloat("size", size);
        tag.putInt("fragments", fragments);
        tag.putFloat("speed", throwSpeed);
        return tag;
    }

    public static ChargeSpec load(CompoundTag tag) {
        return new ChargeSpec(Ids.parse(Nbt.getString(tag, "warhead")), Nbt.getInt(tag, "fuse"),
                Nbt.getFloat(tag, "bounce"), Nbt.getBoolean(tag, "sticky"), Nbt.getBoolean(tag, "impact"), Nbt.getFloat(tag, "size"),
                Nbt.getInt(tag, "fragments"), Nbt.getFloat(tag, "speed"));
    }
}
