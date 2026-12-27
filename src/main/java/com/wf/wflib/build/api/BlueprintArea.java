package com.wf.wflib.build.api;

import com.wf.wflib.build.plan.BlueprintConfig;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jetbrains.annotations.Nullable;

/** @param closed both corners are set */
public record BlueprintArea(ResourceKey<Level> level, BlockPos from, BlockPos to, boolean closed) {

    public static final Codec<BlueprintArea> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceKey.codec(Registries.DIMENSION).fieldOf("level").forGetter(BlueprintArea::level),
            BlockPos.CODEC.fieldOf("from").forGetter(BlueprintArea::from),
            BlockPos.CODEC.fieldOf("to").forGetter(BlueprintArea::to),
            Codec.BOOL.fieldOf("closed").forGetter(BlueprintArea::closed)).apply(i, BlueprintArea::new));

    public static final StreamCodec<FriendlyByteBuf, BlueprintArea> STREAM_CODEC = StreamCodec.composite(
            ResourceKey.streamCodec(Registries.DIMENSION), BlueprintArea::level,
            BlockPos.STREAM_CODEC, BlueprintArea::from,
            BlockPos.STREAM_CODEC, BlueprintArea::to,
            ByteBufCodecs.BOOL, BlueprintArea::closed,
            BlueprintArea::new);

    public BoundingBox box() {
        return BoundingBox.fromCorners(from, to);
    }

    public static boolean fits(BoundingBox box) {
        return BlueprintConfig.limits().fits(box.getXSpan(), box.getYSpan(), box.getZSpan());
    }

    /** One face out by {@code step}, in if negative; null: too large or gone. */
    @Nullable
    public BlueprintArea moved(Direction face, int step) {
        BoundingBox box = box();
        BlockPos min = new BlockPos(box.minX(), box.minY(), box.minZ());
        BlockPos max = new BlockPos(box.maxX(), box.maxY(), box.maxZ());
        if (face.getAxisDirection() == Direction.AxisDirection.POSITIVE) {
            max = max.relative(face, step);
        } else {
            min = min.relative(face, step);
        }
        return min.getX() > max.getX() || min.getY() > max.getY() || min.getZ() > max.getZ()
                || !fits(BoundingBox.fromCorners(min, max)) ? null : new BlueprintArea(level, min, max, true);
    }
}
