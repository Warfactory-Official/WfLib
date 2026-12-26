package com.wf.wflib.fire.melt;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.wf.wflib.compat.api.GregtechCompat;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.fire.api.Melting;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.DataMapsUpdatedEvent;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Melting point per block, K: tag {@code wflib:melt_proof} (never) > data map {@code wflib:melting}
 * ({@code data/<ns>/data_maps/block/melting.json}, block or tag -> {@code {"point": K}}) > GregTech material > tag
 * {@code wflib:metallic} ({@link Melting#STEEL}).
 */
@EventBusSubscriber(modid = WFLib.MODID)
public final class MeltTable {
    public static final int NEVER = Integer.MAX_VALUE;
    public static final TagKey<Block> METALLIC = tag("metallic"), MELT_PROOF = tag("melt_proof");

    public record Point(int kelvin) {
        static final Codec<Point> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(1, NEVER).fieldOf("point").forGetter(Point::kelvin)).apply(i, Point::new));
    }

    public static final DataMapType<Block, Point> MELTING = DataMapType.builder(
            Ids.of(WFLib.MODID, "melting"), Registries.BLOCK, Point.CODEC).build();

    private static final Map<Block, Integer> POINTS = new ConcurrentHashMap<>();

    private MeltTable() {
    }

    private static TagKey<Block> tag(String path) {
        return TagKey.create(Registries.BLOCK, Ids.of(WFLib.MODID, path));
    }

    /** {@link #NEVER} = not a metal. */
    public static int point(BlockState state) {
        return state.isAir() ? NEVER : POINTS.computeIfAbsent(state.getBlock(), MeltTable::resolve);
    }

    @SuppressWarnings("deprecation")
    private static int resolve(Block block) {
        BlockState state = block.defaultBlockState();
        if (state.is(MELT_PROOF) || block.defaultDestroyTime() < 0) {
            return NEVER;
        }
        Point data = block.builtInRegistryHolder().getData(MELTING);
        if (data != null) {
            return data.kelvin();
        }
        int material = GregtechCompat.meltingPoint(block);
        if (material > 0) {
            return material;
        }
        return state.is(METALLIC) ? Melting.STEEL : NEVER;
    }

    @SubscribeEvent
    public static void onTagsUpdated(TagsUpdatedEvent event) {
        POINTS.clear();
    }

    @SubscribeEvent
    public static void onDataMapsUpdated(DataMapsUpdatedEvent event) {
        POINTS.clear();
    }

    @EventBusSubscriber(modid = WFLib.MODID)
    public static final class Types {
        @SubscribeEvent
        public static void register(RegisterDataMapTypesEvent event) {
            event.register(MELTING);
        }
    }
}
