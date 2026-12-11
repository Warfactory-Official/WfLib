package com.wf.wflib.colony.client;

import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.glyphid.GlyphidAnatomy;
import com.wf.wflib.colony.glyphid.GlyphidSkeleton;
import com.wf.wflib.fx.api.Blood;
import com.wf.wflib.fx.api.FlywheelEffectManager;
import com.wf.wflib.fx.api.WFBursts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.Map;
import java.util.WeakHashMap;

/** Living bugs bleeding from a severed part drip at the stump; a splat each {@link #SPACING} walked => trail. */
final class GlyphidBlood {

    /** Drop every {@code round(DRIP / bleed)} ticks; standard plan: back 3, jaws 30. */
    private static final double DRIP = 0.1;
    private static final int DROPS = 3;
    private static final double SPACING = 0.5;
    private static final float SPLAT = 0.4f;

    private static final Map<EntityGlyphid, Vec3> LAST_SPLAT = new WeakHashMap<>();

    private GlyphidBlood() {
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.isPaused() || !FlywheelEffectManager.isAvailable(level)) {
            return;
        }
        for (Entity e : level.entitiesForRendering()) {
            if (e instanceof EntityGlyphid bug && bug.isAlive() && bug.lost() != 0) {
                var plan = bug.caste().plan();
                for (GlyphidAnatomy.Part p : GlyphidAnatomy.Part.VALUES) {
                    if (plan.bleed(p) > 0 && (bug.lost() & p.bit()) != 0
                            && bug.tickCount % Math.max(1, Math.round(DRIP / plan.bleed(p))) == 0) {
                        drip(level, bug, p);
                    }
                }
            }
        }
    }

    private static void drip(ClientLevel level, EntityGlyphid bug, GlyphidAnatomy.Part part) {
        int root = GlyphidSkeleton.indices(part.bodies)[0];
        double s = bug.getGlyphidScale();
        Vector3d at = new Vector3d(GlyphidSkeleton.PARTS[root].pivot()).mul(s).rotateY(Math.toRadians(-bug.yBodyRot))
                .add(bug.getX(), bug.getY(), bug.getZ());
        Vec3 v = bug.getDeltaMovement().scale(20);
        FlywheelEffectManager.spawn(WFBursts.bloodDrops(level, at.x, at.y, at.z, v.x, v.y, v.z, DROPS, Blood.GLYPHID,
                level.random));
        Vec3 last = LAST_SPLAT.get(bug);
        if (last == null || last.distanceToSqr(at.x, last.y, at.z) > SPACING * SPACING * s * s) {
            FlywheelEffectManager.spawn(WFBursts.bloodSplat(level, at.x, at.y, at.z,
                    (float) (SPLAT * s) * (0.7f + 0.6f * level.random.nextFloat()), Blood.GLYPHID, level.random));
            LAST_SPLAT.put(bug, new Vec3(at.x, at.y, at.z));
        }
    }
}
