package com.wf.wflib.colony.api.capability;

import com.wf.wflib.core.api.WFLib;
import net.minecraft.resources.ResourceLocation;
import com.wf.wflib.platform.ids.Ids;

/** Built-in capability tags. Any id works; these are the ones WFLib's tactics ask for. */
public final class GlyphidTags {

    /** Closes and fights at contact range. */
    public static final ResourceLocation ASSAULT = tag("assault");
    /** Hurts a target from range. */
    public static final ResourceLocation RANGED = tag("ranged");
    /** Shells a position from range. */
    public static final ResourceLocation SIEGE = tag("siege");
    /** Walks somewhere and destroys it, itself included. */
    public static final ResourceLocation SABOTAGE = tag("sabotage");
    /** Opens a wall. */
    public static final ResourceLocation BREACH = tag("breach");
    /** Denies an area. */
    public static final ResourceLocation AREA = tag("area");
    /** More bugs, on death. */
    public static final ResourceLocation REINFORCE = tag("reinforce");
    /** Founds nests. */
    public static final ResourceLocation COLONIZE = tag("colonize");

    private GlyphidTags() {
    }

    private static ResourceLocation tag(String path) {
        return Ids.of(WFLib.MODID, path);
    }
}
