package com.wf.wflib.flag;

import com.wf.wflib.flag.api.FlagImage;
import com.wf.wflib.flag.api.FlagRefusal;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Predicate;

/**
 * Who may use which picture. {@code locked}: {@code factionFlagsOnly}; {@code taken}: the item was a placed flag;
 * {@code faction}: the player's, null = none.
 */
public final class FlagRules {
    private FlagRules() {
    }

    /** @param held picture already on the item */
    public static boolean mayChoose(boolean locked, @Nullable UUID faction, @Nullable FlagImage held, boolean taken, FlagImage image,
                                    Predicate<ResourceLocation> offered) {
        if (locked && faction == null) {
            return false;
        }
        if (image.equals(held) && (taken || !locked)) {
            return true;
        }
        return switch (image) {
            case FlagImage.Faction own -> own.id().equals(faction);
            case FlagImage.Resource resource -> !locked && offered.test(resource.id());
        };
    }

    /** @return null: allowed */
    @Nullable
    public static FlagRefusal place(boolean locked, @Nullable UUID faction, FlagImage image, boolean taken) {
        if (!locked) {
            return null;
        }
        if (faction == null) {
            return FlagRefusal.NO_FACTION;
        }
        return taken || image.equals(new FlagImage.Faction(faction)) ? null : FlagRefusal.NOT_YOURS;
    }
}
