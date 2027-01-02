package com.wf.wflib.flag.api;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

public final class FlagDefaults {
    /** Flag image id; also what an unresolvable image shows. */
    public static final ResourceLocation WHITE = Ids.of(WFLib.MODID, "white");
    /** Path prefix, in this mod's namespace, of the server's own pictures. */
    public static final String CUSTOM = "custom/";
    public static final FlagChoice PLAIN = new FlagChoice(new FlagImage.Resource(WHITE), FlagSize.MEDIUM, false);
    /** Claims rule on blocks: a flag counts as this one. */
    public static final Block CLAIM_PROXY = Blocks.WHITE_BANNER;

    private FlagDefaults() {
    }
}
