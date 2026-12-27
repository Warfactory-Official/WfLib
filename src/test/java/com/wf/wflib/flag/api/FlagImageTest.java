package com.wf.wflib.flag.api;

import com.mojang.serialization.JsonOps;
import com.wf.wflib.platform.ids.Ids;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class FlagImageTest {
    @Test
    void bothKindsSurviveTheCodec() {
        for (FlagImage image : List.of(new FlagImage.Resource(Ids.of("some_pack", "squad/red_fox")), new FlagImage.Faction(UUID.randomUUID()))) {
            var json = FlagImage.CODEC.encodeStart(JsonOps.INSTANCE, image).getOrThrow();
            assertEquals(image, FlagImage.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
            assertEquals(image, FlagImage.parse(image.toString()));
        }
    }

    @Test
    void malformedTextIsNoImage() {
        for (String text : List.of("", "faction ", "faction nobody", "Not An Id", "a:b:c")) {
            assertNull(FlagImage.parse(text), text);
        }
    }
}
