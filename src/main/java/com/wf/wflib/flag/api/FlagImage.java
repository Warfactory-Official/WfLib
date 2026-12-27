package com.wf.wflib.flag.api;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** Reference to a flag's picture; text form {@code <namespace>:<path>} or {@code faction <uuid>}. */
public sealed interface FlagImage {
    String FACTION = "faction ";
    Codec<FlagImage> CODEC = Codec.STRING.comapFlatMap(text -> {
        FlagImage image = parse(text);
        return image == null ? DataResult.error(() -> "not a flag image: " + text) : DataResult.success(image);
    }, FlagImage::toString);

    /** {@code textures/flag/<path>.png} of the namespace. */
    record Resource(ResourceLocation id) implements FlagImage {
        @Override
        public String toString() {
            return id.toString();
        }
    }

    /** Whatever flag the WarForge faction flies now. */
    record Faction(UUID id) implements FlagImage {
        @Override
        public String toString() {
            return FACTION + id;
        }
    }

    @Nullable
    static FlagImage parse(String text) {
        if (text.startsWith(FACTION)) {
            try {
                return new Faction(UUID.fromString(text.substring(FACTION.length())));
            } catch (IllegalArgumentException malformed) {
                return null;
            }
        }
        ResourceLocation id = text.isEmpty() ? null : Ids.tryParse(text);
        return id == null ? null : new Resource(id);
    }
}
