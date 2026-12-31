package com.wf.wflib.round.api;

import com.wf.wflib.core.api.Turn;
import net.minecraft.world.phys.Vec3;

public record RoundEnded(long key, double x, double y, double z, RoundEnd reason) {

    public Vec3 position() {
        return new Vec3(this.x, this.y, this.z);
    }

    RoundEnded seen(Turn t) {
        return t.isNone() ? this
                : new RoundEnded(this.key, t.x(this.x, this.z), this.y, t.z(this.x, this.z), this.reason);
    }
}
