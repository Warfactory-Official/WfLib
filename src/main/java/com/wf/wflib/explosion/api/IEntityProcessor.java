package com.wf.wflib.explosion.api;

import com.wf.wflib.core.api.Turn;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Map;

public interface IEntityProcessor {

    /** Per hit {@link Player}: knockback impulse, world-space velocity delta, forwarded to its client. Never null. */
    Map<Player, Vec3> process(ExplosionAEF explosion, Level level, double x, double y, double z, float size);

    /** Reach from a blast of {@code size}. */
    default float blastRadius(ExplosionAEF explosion, float size) {
        return size * 2.0F;
    }

    /** The same, for a blast seen from another face of the ground. */
    default IEntityProcessor turned(Turn turn) {
        return this;
    }
}
