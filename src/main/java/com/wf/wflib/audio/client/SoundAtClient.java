package com.wf.wflib.audio.client;

import com.wf.wflib.audio.ShotPacket;
import com.wf.wflib.audio.SoundAtPacket;
import com.wf.wflib.audio.api.client.Reports;
import com.wf.wflib.audio.api.client.SoundScheduler;
import com.wf.wflib.audio.api.client.Sounds;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

public final class SoundAtClient {
    private SoundAtClient() {
    }

    public static void handle(SoundAtPacket p) {
        if (Minecraft.getInstance().level != null) {
            Sounds.at(p.layers(), p.x(), p.y(), p.z(), p.category(), p.seed());
        }
    }

    public static void handle(ShotPacket p) {
        if (Minecraft.getInstance().level != null) {
            Reports.shot(p.owner(), p.body().orElse(null), p.report().orElse(null), new Vec3(p.x(), p.y(), p.z()),
                    SoundScheduler.now(0));
        }
    }
}
