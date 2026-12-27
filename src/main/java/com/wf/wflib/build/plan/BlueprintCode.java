package com.wf.wflib.build.plan;

import com.wf.wflib.build.api.BlueprintLimits;
import com.wf.wflib.build.api.BlockSettings;
import com.wf.wflib.build.api.BlueprintFormat.BlueprintException;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * A blueprint as players pass it around: {@code WFB-} + base64url of
 * {@code version, zlib(name, size, states, (run, state)*[, texts, (step, text)*])}. Input is hostile: every count is checked against what is
 * left before anything is read or allocated for it, and nothing but {@link BlueprintException} comes out.
 */
public final class BlueprintCode {

    public static final String PREFIX = "WFB-";
    public static final int MAX_NAME = 32;
    static final int MAX_STATE = 256;
    /** Blocks with settings. */
    static final int MAX_SET = 1 << 18;
    private static final int VERSION = 1;

    private BlueprintCode() {
    }

    /**
     * @param cells Y, Z, X order; 0 = nothing, else 1 + index into {@code states}
     * @param settings by index into {@code cells}, never of a 0
     */
    public record Raw(String name, int x, int y, int z, List<String> states, int[] cells, Int2ObjectMap<String> settings) {
        public Raw(String name, int x, int y, int z, List<String> states, int[] cells) {
            this(name, x, y, z, states, cells, Int2ObjectMaps.emptyMap());
        }
    }

    public static byte[] encode(Raw raw, BlueprintLimits limits) throws BlueprintException {
        limits.check(raw.x, raw.y, raw.z);
        if (raw.states.size() > limits.states()) {
            throw new BlueprintException("more than " + limits.states() + " kinds of block");
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        text(out, cleanName(raw.name));
        varint(out, raw.x);
        varint(out, raw.y);
        varint(out, raw.z);
        varint(out, raw.states.size());
        for (String state : raw.states) {
            text(out, state);
        }
        for (int at = 0; at < raw.cells.length; ) {
            int run = 1;
            while (at + run < raw.cells.length && raw.cells[at + run] == raw.cells[at]) {
                run++;
            }
            varint(out, run);
            varint(out, raw.cells[at]);
            at += run;
        }
        if (!raw.settings.isEmpty()) {
            settings(out, raw.settings, limits);
        }
        byte[] packed = out.size() > limits.inflated() ? null : deflate(out.toByteArray(), limits.bytes());
        if (packed == null) {
            throw new BlueprintException("too detailed for a blueprint, take a smaller area");
        }
        return packed;
    }

    public static Raw decode(byte[] bytes, BlueprintLimits limits) throws BlueprintException {
        if (bytes.length < 2 || bytes.length > limits.bytes()) {
            throw damaged();
        }
        if (bytes[0] != VERSION) {
            throw new BlueprintException("blueprint code is from another version");
        }
        Reader in = new Reader(inflate(bytes, limits.inflated()));
        String name = cleanName(in.text(MAX_NAME * 4));
        int x = in.count(1, BlueprintLimits.CEILING.side());
        int y = in.count(1, BlueprintLimits.CEILING.side());
        int z = in.count(1, BlueprintLimits.CEILING.side());
        limits.check(x, y, z);
        int kinds = in.count(0, limits.states());
        List<String> states = new ArrayList<>();
        for (int i = 0; i < kinds; i++) {
            String state = in.text(MAX_STATE);
            if (!state.chars().allMatch(BlueprintCode::stateChar)) {
                throw damaged();
            }
            states.add(state);
        }
        int volume = x * y * z;
        // Once over the runs first: only a sound code gets its memory.
        int runs = in.at;
        for (int at = 0; at < volume; ) {
            at += in.count(1, volume - at);
            in.count(0, kinds);
        }
        int end = in.at;
        in.at = runs;
        int[] cells = new int[volume];
        for (int at = 0; at < volume; ) {
            int run = in.count(1, volume - at);
            Arrays.fill(cells, at, at + run, in.count(0, kinds));
            at += run;
        }
        in.at = end;
        return new Raw(name, x, y, z, List.copyOf(states), cells, in.left() == 0 ? Int2ObjectMaps.emptyMap() : settings(in, cells, limits));
    }

    private static void settings(ByteArrayOutputStream out, Int2ObjectMap<String> settings, BlueprintLimits limits) throws BlueprintException {
        if (settings.size() > MAX_SET) {
            throw new BlueprintException("more than " + MAX_SET + " machines and pipes");
        }
        Map<String, Integer> texts = new LinkedHashMap<>();
        int[] where = settings.keySet().toIntArray();
        Arrays.sort(where);
        for (int at : where) {
            texts.putIfAbsent(settings.get(at), texts.size());
        }
        if (texts.size() > limits.states()) {
            throw new BlueprintException("more than " + limits.states() + " different machine settings");
        }
        varint(out, texts.size());
        texts.keySet().forEach(text -> text(out, text));
        varint(out, where.length);
        int last = -1;
        for (int at : where) {
            varint(out, at - last);
            varint(out, texts.get(settings.get(at)));
            last = at;
        }
    }

    private static Int2ObjectMap<String> settings(Reader in, int[] cells, BlueprintLimits limits) throws BlueprintException {
        int kinds = in.count(1, limits.states());
        List<String> texts = new ArrayList<>();
        for (int i = 0; i < kinds; i++) {
            String text = in.text(BlockSettings.MAX);
            if (text.chars().anyMatch(c -> c < ' ' || c == 0x7F)) {
                throw damaged();
            }
            texts.add(text);
        }
        int count = in.count(1, Math.min(MAX_SET, in.left() / 2));
        Int2ObjectMap<String> settings = new Int2ObjectOpenHashMap<>(count);
        int at = -1;
        for (int i = 0; i < count; i++) {
            at += in.count(1, cells.length - 1 - at);
            if (cells[at] == 0) {
                throw damaged();
            }
            settings.put(at, texts.get(in.count(0, kinds - 1)));
        }
        if (in.left() != 0) {
            throw damaged();
        }
        return settings;
    }

    public static String toText(byte[] bytes) {
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** White space is ignored: chats wrap long lines. */
    public static byte[] fromText(String text, BlueprintLimits limits) throws BlueprintException {
        if (text.length() > 2 * limits.text()) {
            throw new BlueprintException("too long for a blueprint code");
        }
        String bare = text.replaceAll("\\s+", "");
        if (!bare.startsWith(PREFIX)) {
            throw new BlueprintException("not a blueprint code");
        }
        if (bare.length() > limits.text()) {
            throw new BlueprintException("too long for a blueprint code");
        }
        try {
            return Base64.getUrlDecoder().decode(bare.substring(PREFIX.length()));
        } catch (IllegalArgumentException e) {
            throw damaged();
        }
    }

    /** No colour codes, control characters or direction marks: it is shown to other players. */
    public static String cleanName(String name) {
        StringBuilder out = new StringBuilder();
        name.codePoints().filter(c -> c != '\u00a7' && switch (Character.getType(c)) {
            case Character.CONTROL, Character.FORMAT, Character.SURROGATE, Character.PRIVATE_USE, Character.UNASSIGNED,
                 Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR -> false;
            default -> true;
        }).forEach(c -> {
            if (out.length() + Character.charCount(c) <= MAX_NAME) {
                out.appendCodePoint(c);
            }
        });
        return out.toString().strip();
    }

    private static boolean stateChar(int c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || "_.:/-=,[]".indexOf(c) >= 0;
    }

    private static BlueprintException damaged() {
        return new BlueprintException("blueprint code is damaged");
    }

    private static byte[] deflate(byte[] raw, int max) {
        Deflater deflater = new Deflater();
        try {
            deflater.setInput(raw);
            deflater.finish();
            byte[] out = new byte[max];
            out[0] = VERSION;
            int size = 1 + deflater.deflate(out, 1, max - 1);
            return deflater.finished() ? Arrays.copyOf(out, size) : null;
        } finally {
            deflater.end();
        }
    }

    /** {@link Inflater#finished()} includes the checksum. */
    private static byte[] inflate(byte[] bytes, int max) throws BlueprintException {
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(bytes, 1, bytes.length - 1);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] block = new byte[8192];
            while (!inflater.finished()) {
                int size = inflater.inflate(block);
                if (size == 0 && !inflater.finished() || out.size() + size > max) {
                    throw damaged();
                }
                out.write(block, 0, size);
            }
            if (inflater.getRemaining() != 0) {
                throw damaged();
            }
            return out.toByteArray();
        } catch (DataFormatException e) {
            throw damaged();
        } finally {
            inflater.end();
        }
    }

    private static void varint(ByteArrayOutputStream out, int value) {
        while (value > 0x7F) {
            out.write(value & 0x7F | 0x80);
            value >>>= 7;
        }
        out.write(value);
    }

    private static void text(ByteArrayOutputStream out, String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        varint(out, bytes.length);
        out.writeBytes(bytes);
    }

    private static final class Reader {
        private final byte[] bytes;
        private int at;

        Reader(byte[] bytes) {
            this.bytes = bytes;
        }

        int left() {
            return bytes.length - at;
        }

        int count(int min, int max) throws BlueprintException {
            long value = 0;
            for (int shift = 0; shift < 35; shift += 7) {
                if (left() < 1) {
                    throw damaged();
                }
                byte b = bytes[at++];
                value |= (long) (b & 0x7F) << shift;
                if (b >= 0) {
                    if (value < min || value > max) {
                        throw damaged();
                    }
                    return (int) value;
                }
            }
            throw damaged();
        }

        String text(int max) throws BlueprintException {
            int size = count(0, max);
            if (size > left()) {
                throw damaged();
            }
            try {
                String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes, at, size)).toString();
                at += size;
                return text;
            } catch (CharacterCodingException e) {
                throw damaged();
            }
        }
    }
}
