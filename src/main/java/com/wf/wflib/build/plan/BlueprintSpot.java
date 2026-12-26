package com.wf.wflib.build.plan;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.wf.wflib.build.api.Blueprint;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;

/**
 * Where a blueprint's building is to stand.
 *
 * @param corner lowest, of the turned building
 */
public record BlueprintSpot(ResourceKey<Level> level, BlockPos corner, Rotation turn) {

    public static final Codec<BlueprintSpot> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceKey.codec(Registries.DIMENSION).fieldOf("level").forGetter(BlueprintSpot::level),
            BlockPos.CODEC.fieldOf("corner").forGetter(BlueprintSpot::corner),
            Rotation.CODEC.fieldOf("turn").forGetter(BlueprintSpot::turn)).apply(i, BlueprintSpot::new));

    public static final StreamCodec<FriendlyByteBuf, BlueprintSpot> STREAM_CODEC = StreamCodec.composite(
            ResourceKey.streamCodec(Registries.DIMENSION), BlueprintSpot::level,
            BlockPos.STREAM_CODEC, BlueprintSpot::corner,
            ByteBufCodecs.idMapper(i -> Rotation.values()[i & 3], Rotation::ordinal), BlueprintSpot::turn,
            BlueprintSpot::new);

    /** Middle of the near side on {@code at}, the rest away from the player. */
    public static BlueprintSpot before(ResourceKey<Level> level, BlockPos at, Direction facing, Vec3i size, Rotation turn) {
        Vec3i turned = Blueprint.turned(size, turn);
        int x = facing.getAxis() == Direction.Axis.X ? facing.getStepX() > 0 ? 0 : turned.getX() - 1 : turned.getX() / 2;
        int z = facing.getAxis() == Direction.Axis.Z ? facing.getStepZ() > 0 ? 0 : turned.getZ() - 1 : turned.getZ() / 2;
        return new BlueprintSpot(level, at.offset(-x, 0, -z), turn);
    }

    /** A quarter clockwise round the middle. */
    public BlueprintSpot turned(Vec3i size) {
        int half = Math.floorDiv(size.getX() - size.getZ(), 2);
        // Same rounding there and back, or four turns walk away.
        int shift = turn.ordinal() % 2 == 0 ? half : -half;
        return new BlueprintSpot(level, corner.offset(shift, 0, -shift), turn.getRotated(Rotation.CLOCKWISE_90));
    }

    public BlueprintSpot moved(Direction way, int blocks) {
        return new BlueprintSpot(level, corner.relative(way, blocks), turn);
    }

    public int degrees() {
        return turn.ordinal() * 90;
    }
}
