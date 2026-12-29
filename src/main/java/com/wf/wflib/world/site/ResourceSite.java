package com.wf.wflib.world.site;

import com.wf.wflib.platform.ids.Ids;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

/**
 * One group of nearby decided cells. {@code x, z, radius} in blocks; {@code cells} = system cells; {@code rolled} =
 * known without an operator override.
 */
public record ResourceSite(int id, String system, String target, int x, int z, int radius, int cells,
        boolean rolled) {

    /**
     * Display name of a target: lang key {@code wflib.resource.<namespace>.<path>}, else the path without
     * {@code _deposit}, title-cased.
     */
    public static MutableComponent name(String target) {
        ResourceLocation id = Ids.tryParse(target);
        if (id == null) {
            return Component.literal(target);
        }
        return Component.translatableWithFallback("wflib.resource." + id.getNamespace() + "." + id.getPath(),
                pretty(id.getPath()));
    }

    static String pretty(String path) {
        String base = path.substring(path.lastIndexOf('/') + 1);
        if (base.endsWith("_deposit")) {
            base = base.substring(0, base.length() - "_deposit".length());
        }
        StringBuilder out = new StringBuilder();
        for (String word : base.split("_")) {
            if (!word.isEmpty()) {
                out.append(out.isEmpty() ? "" : " ").append(Character.toUpperCase(word.charAt(0)))
                        .append(word, 1, word.length());
            }
        }
        return out.toString();
    }
}
