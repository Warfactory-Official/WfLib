package com.wf.wflib.platform.nbt;

import com.wf.wflib.platform.threading.AnyThread;
import java.io.IOException;
import java.io.InputStream;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

/**
 * Tag getters with absent-key defaults, identical on every supported Minecraft version. A missing or wrongly typed
 * entry yields {@code 0}, {@code false}, {@code ""}, an empty array, an empty compound or an empty list, or the
 * explicit default where one is passed. No signature exposes {@code Optional}. A {@code (tag, key, def)} overload
 * returns {@code def} for an absent or wrongly typed entry; {@link CompoundTag}
 * numeric getters accept any numeric tag, {@link ListTag} numeric getters need the exact tag id.
 */
@AnyThread
public final class Nbt {
    private Nbt() {
    }

    /** Type id accepted by {@link #contains(CompoundTag, String, int)} for any numeric tag; the default overloads gate on it. */
    public static final int ANY_NUMERIC = 99;

    /** {@code tag.getAsString()}: raw value of a string tag, SNBT of any other tag. */
    public static String getAsString(Tag tag) {
        return tag.getAsString();
    }

    /** Empty tag. */
    public static CompoundTag tag() {
        return new CompoundTag();
    }

    /** Gzipped tag file, no size limit: trusted input only. */
    public static CompoundTag readCompressed(InputStream in) throws IOException {
        return NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
    }

    /** {@code null} unless the entry is an int array of length 3. */
    @Nullable
    public static BlockPos readBlockPos(CompoundTag tag, String key) {
        int[] a = tag.getIntArray(key);
        return a.length == 3 ? new BlockPos(a[0], a[1], a[2]) : null;
    }

    public static Tag writeBlockPos(BlockPos pos) {
        return new IntArrayTag(new int[] {pos.getX(), pos.getY(), pos.getZ()});
    }

    public static boolean contains(CompoundTag tag, String key) {
        return tag.contains(key);
    }

    public static boolean contains(CompoundTag tag, String key, int type) {
        return tag.contains(key, type);
    }

    /** Tag id of the entry, {@code 0} when absent. */
    public static int getTagType(CompoundTag tag, String key) {
        return tag.getTagType(key);
    }

    public static Set<String> keys(CompoundTag tag) {
        return tag.getAllKeys();
    }

    public static void remove(CompoundTag tag, String key) {
        tag.remove(key);
    }

    public static void putIntArray(CompoundTag tag, String key, int[] value) {
        tag.putIntArray(key, value);
    }

    public static void putLongArray(CompoundTag tag, String key, long[] value) {
        tag.putLongArray(key, value);
    }

    public static void putUUID(CompoundTag tag, String key, UUID value) {
        tag.putUUID(key, value);
    }

    public static boolean hasUUID(CompoundTag tag, String key) {
        return tag.hasUUID(key);
    }

    public static UUID getUUID(CompoundTag tag, String key) {
        return tag.getUUID(key);
    }

    public static byte getByte(CompoundTag tag, String key) {
        return tag.getByte(key);
    }

    public static byte getByte(CompoundTag tag, String key, byte def) {
        return tag.contains(key, ANY_NUMERIC) ? tag.getByte(key) : def;
    }

    public static short getShort(CompoundTag tag, String key) {
        return tag.getShort(key);
    }

    public static short getShort(CompoundTag tag, String key, short def) {
        return tag.contains(key, ANY_NUMERIC) ? tag.getShort(key) : def;
    }

    public static int getInt(CompoundTag tag, String key) {
        return tag.getInt(key);
    }

    public static int getInt(CompoundTag tag, String key, int def) {
        return tag.contains(key, ANY_NUMERIC) ? tag.getInt(key) : def;
    }

    public static long getLong(CompoundTag tag, String key) {
        return tag.getLong(key);
    }

    public static long getLong(CompoundTag tag, String key, long def) {
        return tag.contains(key, ANY_NUMERIC) ? tag.getLong(key) : def;
    }

    public static float getFloat(CompoundTag tag, String key) {
        return tag.getFloat(key);
    }

    public static float getFloat(CompoundTag tag, String key, float def) {
        return tag.contains(key, ANY_NUMERIC) ? tag.getFloat(key) : def;
    }

    public static double getDouble(CompoundTag tag, String key) {
        return tag.getDouble(key);
    }

    public static double getDouble(CompoundTag tag, String key, double def) {
        return tag.contains(key, ANY_NUMERIC) ? tag.getDouble(key) : def;
    }

    public static boolean getBoolean(CompoundTag tag, String key) {
        return tag.getBoolean(key);
    }

    public static boolean getBoolean(CompoundTag tag, String key, boolean def) {
        return tag.contains(key, ANY_NUMERIC) ? tag.getBoolean(key) : def;
    }

    public static String getString(CompoundTag tag, String key) {
        return tag.getString(key);
    }

    public static String getString(CompoundTag tag, String key, String def) {
        return tag.contains(key, 8) ? tag.getString(key) : def;
    }

    public static byte[] getByteArray(CompoundTag tag, String key) {
        return tag.getByteArray(key);
    }

    public static int[] getIntArray(CompoundTag tag, String key) {
        return tag.getIntArray(key);
    }

    public static long[] getLongArray(CompoundTag tag, String key) {
        return tag.getLongArray(key);
    }

    public static CompoundTag getCompound(CompoundTag tag, String key) {
        return tag.getCompound(key);
    }

    /** Empty when absent, not a list, or non-empty with an element type other than {@code elementType}. */
    public static ListTag getList(CompoundTag tag, String key, int elementType) {
        return tag.getList(key, elementType);
    }

    /**
     * Tag id of the first element. Unspecified for an empty list (1.21.1 keeps the stored type byte of a list loaded
     * empty, 26.1 yields {@code 0}): test {@code size()} first.
     */
    public static int elementType(ListTag list) {
        return list.getElementType();
    }

    /** {@code 0} unless the element exists with exactly this tag id (also {@code getInt}, {@code getFloat}, {@code getDouble}). */
    public static short getShort(ListTag list, int index) {
        return list.getShort(index);
    }

    public static int getInt(ListTag list, int index) {
        return list.getInt(index);
    }

    public static float getFloat(ListTag list, int index) {
        return list.getFloat(index);
    }

    public static double getDouble(ListTag list, int index) {
        return list.getDouble(index);
    }

    /** SNBT of a non-string element, {@code ""} for a bad index. */
    public static String getString(ListTag list, int index) {
        return list.getString(index);
    }

    public static int[] getIntArray(ListTag list, int index) {
        return list.getIntArray(index);
    }

    public static long[] getLongArray(ListTag list, int index) {
        return list.getLongArray(index);
    }

    public static CompoundTag getCompound(ListTag list, int index) {
        return list.getCompound(index);
    }

    public static ListTag getList(ListTag list, int index) {
        return list.getList(index);
    }
}
