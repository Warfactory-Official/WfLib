package com.wf.wflib.platform.nbt;

import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.ShortTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NbtTest {
    private static CompoundTag sample() {
        CompoundTag t = new CompoundTag();
        t.putByte("b", (byte) 7);
        t.putShort("s", (short) 300);
        t.putInt("i", 70000);
        t.putLong("l", 1L << 40);
        t.putFloat("f", 1.5f);
        t.putDouble("d", 2.5);
        t.putBoolean("z", true);
        t.putString("str", "hello");
        t.putByteArray("ba", new byte[] {1, 2});
        t.putIntArray("ia", new int[] {3, 4});
        t.putLongArray("la", new long[] {5L});
        CompoundTag c = new CompoundTag();
        c.putInt("x", 1);
        t.put("c", c);
        ListTag strings = new ListTag();
        strings.add(StringTag.valueOf("a"));
        t.put("strings", strings);
        return t;
    }

    @Test
    void containsAndTagType() {
        CompoundTag t = sample();
        assertTrue(Nbt.contains(t, "i"));
        assertFalse(Nbt.contains(t, "missing"));
        assertTrue(Nbt.contains(t, "i", Tag.TAG_INT));
        assertFalse(Nbt.contains(t, "i", Tag.TAG_STRING));
        assertTrue(Nbt.contains(t, "i", Nbt.ANY_NUMERIC));
        assertTrue(Nbt.contains(t, "d", Nbt.ANY_NUMERIC));
        assertFalse(Nbt.contains(t, "str", Nbt.ANY_NUMERIC));
        assertEquals(Tag.TAG_INT, Nbt.getTagType(t, "i"));
        assertEquals(Tag.TAG_STRING, Nbt.getTagType(t, "str"));
        assertEquals(0, Nbt.getTagType(t, "missing"));
        assertTrue(Nbt.contains(t, "missing", 0));
        assertFalse(Nbt.contains(t, "i", 0));
    }

    @Test
    void keys() {
        CompoundTag t = new CompoundTag();
        t.putInt("a", 1);
        t.putInt("b", 2);
        assertEquals(Set.of("a", "b"), Nbt.keys(t));
        assertTrue(Nbt.keys(new CompoundTag()).isEmpty());
    }

    @Test
    void uuid() {
        CompoundTag t = new CompoundTag();
        UUID id = UUID.randomUUID();
        assertFalse(Nbt.hasUUID(t, "u"));
        Nbt.putUUID(t, "u", id);
        assertTrue(Nbt.hasUUID(t, "u"));
        assertEquals(id, Nbt.getUUID(t, "u"));
        t.putString("w", "x");
        assertFalse(Nbt.hasUUID(t, "w"));
        t.putIntArray("short", new int[] {1, 2, 3});
        assertFalse(Nbt.hasUUID(t, "short"));
        ListTag quad = new ListTag();
        for (int i = 0; i < 4; i++) quad.add(IntTag.valueOf(i));
        t.put("quad", quad);
        assertFalse(Nbt.hasUUID(t, "quad"));
    }

    @Test
    void numericPresent() {
        CompoundTag t = sample();
        assertEquals((byte) 7, Nbt.getByte(t, "b"));
        assertEquals((short) 300, Nbt.getShort(t, "s"));
        assertEquals(70000, Nbt.getInt(t, "i"));
        assertEquals(1L << 40, Nbt.getLong(t, "l"));
        assertEquals(1.5f, Nbt.getFloat(t, "f"));
        assertEquals(2.5, Nbt.getDouble(t, "d"));
        assertTrue(Nbt.getBoolean(t, "z"));
    }

    @Test
    void numericMissingAndWrongTyped() {
        CompoundTag t = sample();
        for (String k : new String[] {"missing", "str", "c", "ia"}) {
            assertEquals((byte) 0, Nbt.getByte(t, k));
            assertEquals((short) 0, Nbt.getShort(t, k));
            assertEquals(0, Nbt.getInt(t, k));
            assertEquals(0L, Nbt.getLong(t, k));
            assertEquals(0f, Nbt.getFloat(t, k));
            assertEquals(0.0, Nbt.getDouble(t, k));
            assertFalse(Nbt.getBoolean(t, k));
        }
    }

    @Test
    void numericDefaults() {
        CompoundTag t = sample();
        assertEquals((byte) 7, Nbt.getByte(t, "b", (byte) 9));
        assertEquals((byte) 9, Nbt.getByte(t, "missing", (byte) 9));
        assertEquals((byte) 9, Nbt.getByte(t, "str", (byte) 9));
        assertEquals((short) 300, Nbt.getShort(t, "s", (short) 9));
        assertEquals((short) 9, Nbt.getShort(t, "str", (short) 9));
        assertEquals(70000, Nbt.getInt(t, "i", 9));
        assertEquals(9, Nbt.getInt(t, "missing", 9));
        assertEquals(9, Nbt.getInt(t, "c", 9));
        assertEquals(1L << 40, Nbt.getLong(t, "l", 9L));
        assertEquals(9L, Nbt.getLong(t, "ia", 9L));
        assertEquals(1.5f, Nbt.getFloat(t, "f", 9f));
        assertEquals(9f, Nbt.getFloat(t, "missing", 9f));
        assertEquals(2.5, Nbt.getDouble(t, "d", 9.0));
        assertEquals(9.0, Nbt.getDouble(t, "str", 9.0));
        assertTrue(Nbt.getBoolean(t, "z", false));
        assertTrue(Nbt.getBoolean(t, "missing", true));
        assertFalse(Nbt.getBoolean(t, "str", false));
    }

    @Test
    void stringAndArrays() {
        CompoundTag t = sample();
        assertEquals("hello", Nbt.getString(t, "str"));
        assertEquals("", Nbt.getString(t, "missing"));
        assertEquals("", Nbt.getString(t, "i"));
        assertEquals("hello", Nbt.getString(t, "str", "d"));
        assertEquals("d", Nbt.getString(t, "missing", "d"));
        assertEquals("d", Nbt.getString(t, "i", "d"));
        assertArrayEquals(new byte[] {1, 2}, Nbt.getByteArray(t, "ba"));
        assertArrayEquals(new byte[0], Nbt.getByteArray(t, "missing"));
        assertArrayEquals(new byte[0], Nbt.getByteArray(t, "str"));
        assertArrayEquals(new int[] {3, 4}, Nbt.getIntArray(t, "ia"));
        assertArrayEquals(new int[0], Nbt.getIntArray(t, "ba"));
        assertArrayEquals(new long[] {5L}, Nbt.getLongArray(t, "la"));
        assertArrayEquals(new long[0], Nbt.getLongArray(t, "missing"));
    }

    @Test
    void compoundAndList() {
        CompoundTag t = sample();
        assertEquals(1, Nbt.getInt(Nbt.getCompound(t, "c"), "x"));
        assertTrue(Nbt.getCompound(t, "missing").isEmpty());
        assertTrue(Nbt.getCompound(t, "str").isEmpty());
        assertEquals(1, Nbt.getList(t, "strings", Tag.TAG_STRING).size());
        assertTrue(Nbt.getList(t, "strings", Tag.TAG_INT).isEmpty());
        assertTrue(Nbt.getList(t, "missing", Tag.TAG_STRING).isEmpty());
        assertTrue(Nbt.getList(t, "str", Tag.TAG_STRING).isEmpty());
        t.put("empty", new ListTag());
        assertTrue(Nbt.getList(t, "empty", Tag.TAG_INT).isEmpty());
    }

    @Test
    void listElementGating() {
        ListTag shorts = new ListTag();
        shorts.add(ShortTag.valueOf((short) 2));
        assertEquals((short) 2, Nbt.getShort(shorts, 0));
        assertEquals((short) 0, Nbt.getShort(shorts, 1));
        assertEquals((short) 0, Nbt.getShort(shorts, -1));
        assertEquals(0, Nbt.getInt(shorts, 0));
        assertEquals(0f, Nbt.getFloat(shorts, 0));
        assertEquals(0.0, Nbt.getDouble(shorts, 0));

        ListTag ints = new ListTag();
        ints.add(IntTag.valueOf(3));
        assertEquals(3, Nbt.getInt(ints, 0));
        assertEquals(0, Nbt.getInt(ints, 5));
        assertEquals((short) 0, Nbt.getShort(ints, 0));

        ListTag floats = new ListTag();
        floats.add(FloatTag.valueOf(5f));
        assertEquals(5f, Nbt.getFloat(floats, 0));
        assertEquals(0.0, Nbt.getDouble(floats, 0));

        ListTag doubles = new ListTag();
        doubles.add(DoubleTag.valueOf(6.0));
        assertEquals(6.0, Nbt.getDouble(doubles, 0));
        assertEquals(0f, Nbt.getFloat(doubles, 0));
    }

    @Test
    void listStringAndNested() {
        ListTag strings = new ListTag();
        strings.add(StringTag.valueOf("a"));
        assertEquals("a", Nbt.getString(strings, 0));
        assertEquals("", Nbt.getString(strings, 1));
        assertEquals("", Nbt.getString(strings, -1));
        ListTag ints = new ListTag();
        ints.add(IntTag.valueOf(3));
        assertEquals("3", Nbt.getString(ints, 0));

        ListTag arrays = new ListTag();
        arrays.add(new IntArrayTag(new int[] {1, 2}));
        assertArrayEquals(new int[] {1, 2}, Nbt.getIntArray(arrays, 0));
        assertArrayEquals(new int[0], Nbt.getIntArray(arrays, 1));
        assertArrayEquals(new long[0], Nbt.getLongArray(arrays, 0));

        ListTag compounds = new ListTag();
        CompoundTag c = new CompoundTag();
        c.putInt("x", 4);
        compounds.add(c);
        assertEquals(4, Nbt.getInt(Nbt.getCompound(compounds, 0), "x"));
        assertTrue(Nbt.getCompound(compounds, 1).isEmpty());
        assertTrue(Nbt.getCompound(strings, 0).isEmpty());

        ListTag lists = new ListTag();
        lists.add(strings);
        assertEquals(1, Nbt.getList(lists, 0).size());
        assertTrue(Nbt.getList(lists, 1).isEmpty());
        assertTrue(Nbt.getList(strings, 0).isEmpty());
    }

    @Test
    void elementTypeOfNonEmpty() {
        assertEquals(Tag.TAG_STRING, Nbt.elementType(stringList()));
        ListTag ints = new ListTag();
        ints.add(IntTag.valueOf(1));
        assertEquals(Tag.TAG_INT, Nbt.elementType(ints));
    }

    private static ListTag stringList() {
        ListTag l = new ListTag();
        l.add(StringTag.valueOf("a"));
        return l;
    }

    @Test
    void getAsString() {
        assertEquals("raw", Nbt.getAsString(StringTag.valueOf("raw")));
        assertEquals("3", Nbt.getAsString(IntTag.valueOf(3)));
        assertEquals("1b", Nbt.getAsString(ByteTag.valueOf((byte) 1)));
        assertEquals("{x:1}", Nbt.getAsString(Nbt.getCompound(sample(), "c")));
    }

    @Test
    void blockPos() {
        CompoundTag t = new CompoundTag();
        BlockPos p = new BlockPos(1, -2, 3);
        t.put("p", Nbt.writeBlockPos(p));
        assertEquals(p, Nbt.readBlockPos(t, "p"));
        assertNull(Nbt.readBlockPos(t, "missing"));
        t.putIntArray("two", new int[] {1, 2});
        assertNull(Nbt.readBlockPos(t, "two"));
        t.putString("str", "x");
        assertNull(Nbt.readBlockPos(t, "str"));
    }
}
