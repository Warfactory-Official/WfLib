package com.wf.wflib.compat.wfweight;

import com.wf.wfweight.api.CarryModifiers;
import com.wf.wfweight.api.StaminaModifiers;
import com.wf.wflib.artifact.api.Module;
import com.wf.wflib.artifact.api.Modules;
import net.minecraft.world.entity.player.Player;

/** Worn modules through WFWeight: stamina back every tick, resting or sprinting; carry capacity. */
public final class ArtifactWeight {
    private ArtifactWeight() {
    }

    public static void register() {
        StaminaModifiers.register(player -> {
            double share = 0.0D;
            if (player instanceof Player p) {
                for (Module m : Modules.worn(p)) {
                    share += m.staminaPerTick();
                }
            }
            return share;
        });
        CarryModifiers.register(player -> {
            double kg = 0.0D;
            if (player instanceof Player p) {
                for (Module m : Modules.worn(p)) {
                    kg += m.carry();
                }
            }
            return kg;
        });
    }
}
