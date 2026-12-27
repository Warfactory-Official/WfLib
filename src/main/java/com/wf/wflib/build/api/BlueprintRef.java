package com.wf.wflib.build.api;

import com.wf.wflib.build.plan.BlueprintCode;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Vec3i;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.util.regex.Pattern;

/**
 * What a written blueprint item carries; the building stays on the server, so no item grows with it.
 *
 * @param hash becomes a file name, and creative clients write items freely => checked on every way in
 */
public record BlueprintRef(String hash, String name, Vec3i size, int blocks) {

    private static final Pattern HASH = Pattern.compile("[0-9a-f]{64}");

    public static final Codec<BlueprintRef> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.validate(s -> isHash(s) ? DataResult.success(s) : DataResult.error(() -> "not a hash"))
                    .fieldOf("hash").forGetter(BlueprintRef::hash),
            Codec.string(0, BlueprintCode.MAX_NAME).fieldOf("name").forGetter(BlueprintRef::name),
            Vec3i.CODEC.fieldOf("size").forGetter(BlueprintRef::size),
            Codec.INT.fieldOf("blocks").forGetter(BlueprintRef::blocks)).apply(i, BlueprintRef::new));

    public static final StreamCodec<FriendlyByteBuf, BlueprintRef> STREAM_CODEC = StreamCodec.of(
            (buf, ref) -> {
                buf.writeUtf(ref.hash, 64);
                buf.writeUtf(ref.name, BlueprintCode.MAX_NAME);
                buf.writeVarInt(ref.size.getX());
                buf.writeVarInt(ref.size.getY());
                buf.writeVarInt(ref.size.getZ());
                buf.writeVarInt(ref.blocks);
            },
            buf -> new BlueprintRef(buf.readUtf(64), buf.readUtf(BlueprintCode.MAX_NAME),
                    new Vec3i(buf.readVarInt(), buf.readVarInt(), buf.readVarInt()), buf.readVarInt()));

    public BlueprintRef {
        if (!isHash(hash)) {
            throw new IllegalArgumentException("not a hash");
        }
    }

    static boolean isHash(String text) {
        return HASH.matcher(text).matches();
    }

    /** For {@code BlueprintLibrary#load}. */
    public String key() {
        return PlayerBlueprints.MARK + hash;
    }
}
