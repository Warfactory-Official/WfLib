package com.wf.wflib.world.alloc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.wf.wflib.world.api.AllocationSystems;
import com.wf.wflib.world.api.PlacedFeatures;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Optional;

class KnownSchemaTest {

    @BeforeAll
    static void system() {
        if (AllocationSystems.byId(PlacedFeatures.SYSTEM.id()) == null) {
            AllocationSystems.register(PlacedFeatures.SYSTEM);
        }
    }

    private static <T> T roundTrip(Codec<T> codec, String json) {
        T value = codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
        JsonElement written = codec.encodeStart(JsonOps.INSTANCE, value).getOrThrow();
        assertEquals(value, codec.parse(JsonOps.INSTANCE, written).getOrThrow());
        return value;
    }

    private static final String RULE = "{\"system\":\"minecraft:placed_feature\",\"targets\":[\"a:b\"],"
            + "\"mode\":\"assign\"";

    @Test
    void ruleKnownIsOptionalAndRanged() {
        assertEquals(Optional.empty(), roundTrip(ResourceAllocation.Rule.CODEC, RULE + "}").known());
        assertEquals(Optional.of(0.7),
                roundTrip(ResourceAllocation.Rule.CODEC, RULE + ",\"known\":0.7}").known());
        assertTrue(ResourceAllocation.Rule.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(
                RULE + ",\"known\":1.5}")).isError());
    }

    @Test
    void ruleCountAndSpacingAreOptionalAndRanged() {
        var rule = roundTrip(ResourceAllocation.Rule.CODEC, RULE + ",\"count\":4,\"spacing\":6000.0}");
        assertEquals(Optional.of(4), rule.count());
        assertEquals(Optional.of(6000.0), rule.spacing());
        assertEquals(Optional.empty(), roundTrip(ResourceAllocation.Rule.CODEC, RULE + "}").count());
        assertTrue(ResourceAllocation.Rule.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(
                RULE + ",\"count\":0}")).isError());
    }

    @Test
    void paintKnownIsOptional() {
        String paint = "{\"system\":\"minecraft:placed_feature\",\"target\":\"a:b\",\"chunks\":[[1,2]]";
        assertEquals(Optional.empty(), roundTrip(ResourceAllocation.Paint.CODEC, paint + "}").known());
        assertEquals(Optional.of(false),
                roundTrip(ResourceAllocation.Paint.CODEC, paint + ",\"known\":false}").known());
    }
}
