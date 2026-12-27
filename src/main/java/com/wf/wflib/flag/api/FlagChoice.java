package com.wf.wflib.flag.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** What a flag item places. {@code banner}: cloth without a pole, hanging down. */
public record FlagChoice(FlagImage image, FlagSize size, boolean banner) {
    public static final Codec<FlagChoice> CODEC = RecordCodecBuilder.create(i -> i.group(
            FlagImage.CODEC.fieldOf("image").forGetter(FlagChoice::image),
            FlagSize.CODEC.fieldOf("size").forGetter(FlagChoice::size),
            Codec.BOOL.optionalFieldOf("banner", false).forGetter(FlagChoice::banner)).apply(i, FlagChoice::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, FlagChoice> STREAM_CODEC =
            ByteBufCodecs.fromCodecWithRegistries(CODEC);

    /** Wide picture on a banner: hung by its hoist. A faction's flag (often a logo) stays upright. */
    public boolean turned(float aspect) {
        return banner && image instanceof FlagImage.Resource && aspect > 1;
    }

    /** Length of cloth below the edge a banner hangs from. */
    public float drop(float aspect) {
        return turned(aspect) ? size.height * aspect : size.height;
    }

    /** Length of the edge a banner hangs from. */
    public float edge(float aspect) {
        return turned(aspect) ? size.height : size.height * aspect;
    }
}
