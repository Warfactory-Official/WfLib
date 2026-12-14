package com.wf.wflib.round.api;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.nbt.Nbt;

/**
 * World effect owed to an unloaded chunk: a virtual round's block impact ({@code landed == false}: impact event,
 * then land or warhead) or a resting round whose chunk unloaded ({@code landed}: rests again for {@code fuse}).
 * {@code announced}: blast FX + sound already sent at impact time => applied with {@link com.wf.wflib.explosion.api.FxMute}.
 */
public record DeferredImpact(boolean landed, ResourceLocation preset, Vec3 at, Vec3 velocity, BlockPos block,
                             Direction face, @Nullable UUID shooter, @Nullable UUID faction, int fuse, float burrow,
                             boolean announced) {

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("landed", landed);
        tag.putString("preset", preset.toString());
        tag.putDouble("x", at.x);
        tag.putDouble("y", at.y);
        tag.putDouble("z", at.z);
        tag.putDouble("vx", velocity.x);
        tag.putDouble("vy", velocity.y);
        tag.putDouble("vz", velocity.z);
        tag.putLong("block", block.asLong());
        tag.putByte("face", (byte) face.get3DDataValue());
        if (shooter != null) {
            Nbt.putUUID(tag, "shooter", shooter);
        }
        if (faction != null) {
            Nbt.putUUID(tag, "faction", faction);
        }
        tag.putInt("fuse", fuse);
        tag.putFloat("burrow", burrow);
        tag.putBoolean("announced", announced);
        return tag;
    }

    public static DeferredImpact load(CompoundTag tag) {
        return new DeferredImpact(Nbt.getBoolean(tag, "landed"), Ids.parse(Nbt.getString(tag, "preset")),
                new Vec3(Nbt.getDouble(tag, "x"), Nbt.getDouble(tag, "y"), Nbt.getDouble(tag, "z")),
                new Vec3(Nbt.getDouble(tag, "vx"), Nbt.getDouble(tag, "vy"), Nbt.getDouble(tag, "vz")),
                BlockPos.of(Nbt.getLong(tag, "block")), Direction.from3DDataValue(Nbt.getByte(tag, "face")),
                Nbt.hasUUID(tag, "shooter") ? Nbt.getUUID(tag, "shooter") : null,
                Nbt.hasUUID(tag, "faction") ? Nbt.getUUID(tag, "faction") : null, Nbt.getInt(tag, "fuse"), Nbt.getFloat(tag, "burrow"),
                Nbt.getBoolean(tag, "announced"));
    }
}
