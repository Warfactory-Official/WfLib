package com.wf.wflib.colony;

import net.minecraft.nbt.Tag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;

import java.util.UUID;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.nbt.Nbt;

/** An attack in transit: one record standing in for however many glyphids are marching. */
public final class Warband {

    public final UUID id;
    public final UUID origin;
    public double x;
    public double z;
    public final int targetX;
    public final int targetZ;
    public int count;
    public final int tier;
    /** Whether this warband is on the wing: the tier's straight-line assumption made honest. */
    public boolean flying;
    /** Ticks since dispatch, so a warband that can never reach its target can be retired. */
    public int age;
    /** Set once the target is reached. An arrived warband waits there rather than disbanding. */
    public boolean arrived;
    /** Castes still to place, head first; planned at the first materialisation, null before. */
    public @Nullable List<ResourceLocation> roster;
    /** The origin's spawn profile at dispatch: outlives the origin. */
    public @Nullable ResourceLocation profile;

    public Warband(UUID id, UUID origin, double x, double z, int targetX, int targetZ, int count, int tier) {
        this.id = id;
        this.origin = origin;
        this.x = x;
        this.z = z;
        this.targetX = targetX;
        this.targetZ = targetZ;
        this.count = count;
        this.tier = tier;
    }

    public double distanceToTarget() {
        double dx = targetX - x;
        double dz = targetZ - z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    /**
     * Advance toward the target.
     *
     * @return true once the target is reached
     */
    public boolean advance(double speed) {
        age++;
        if (arrived) {
            return true;
        }
        double dx = targetX - x;
        double dz = targetZ - z;
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance <= speed) {
            x = targetX;
            z = targetZ;
            arrived = true;
            return true;
        }
        x += dx / distance * speed;
        z += dz / distance * speed;
        return false;
    }

    public ChunkPos chunk() {
        return new ChunkPos((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        Nbt.putUUID(tag, "id", id);
        Nbt.putUUID(tag, "origin", origin);
        tag.putDouble("x", x);
        tag.putDouble("z", z);
        tag.putInt("tx", targetX);
        tag.putInt("tz", targetZ);
        tag.putInt("count", count);
        tag.putInt("tier", tier);
        tag.putInt("age", age);
        tag.putBoolean("arrived", arrived);
        tag.putBoolean("flying", flying);
        if (profile != null) {
            tag.putString("profile", profile.toString());
        }
        if (roster != null) {
            ListTag list = new ListTag();
            roster.forEach(id -> list.add(StringTag.valueOf(id.toString())));
            tag.put("roster", list);
        }
        return tag;
    }

    public static Warband load(CompoundTag tag) {
        Warband warband = new Warband(Nbt.getUUID(tag, "id"), Nbt.getUUID(tag, "origin"),
                Nbt.getDouble(tag, "x"), Nbt.getDouble(tag, "z"),
                Nbt.getInt(tag, "tx"), Nbt.getInt(tag, "tz"),
                Nbt.getInt(tag, "count"), Nbt.getInt(tag, "tier"));
        warband.age = Nbt.getInt(tag, "age");
        warband.arrived = Nbt.getBoolean(tag, "arrived");
        warband.flying = Nbt.getBoolean(tag, "flying");
        if (Nbt.contains(tag, "profile")) {
            warband.profile = Ids.parse(Nbt.getString(tag, "profile"));
        }
        if (Nbt.contains(tag, "roster")) {
            warband.roster = new ArrayList<>();
            for (Tag t : Nbt.getList(tag, "roster", Tag.TAG_STRING)) {
                warband.roster.add(Ids.parse(Nbt.getAsString(t)));
            }
        }
        return warband;
    }

    @Override
    public String toString() {
        return String.format("%s of %d (T%d) at (%d, %d), %d blocks from (%d, %d)%s",
                flying ? "flight" : "warband",
                count, tier, (int) x, (int) z, (int) distanceToTarget(), targetX, targetZ,
                arrived ? " [waiting]" : "");
    }
}
