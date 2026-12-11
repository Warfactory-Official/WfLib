package com.wf.wflib.colony.api.capability;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * A squad's command to one member: use a capability carrying {@link #tag} on {@link #target} (entity, followed) or
 * {@link #at}. The bug paths to {@link #destination} while the order holds; its own target is ignored.
 *
 * @param at       aim point; with {@code target}, its position when ordered
 * @param standoff stop this far from the aim point (ranged); 0 = go to it
 * @param radius   arrived within this many blocks of {@link #destination}
 * @param until    game time the order lapses at => {@link Status#FAILED}
 */
public record GlyphidOrder(ResourceLocation tag, Vec3 at, @Nullable Entity target, double standoff, double radius,
                           long until) {

    public enum Status {
        RUNNING, DONE, FAILED
    }

    /** Current aim point. */
    public Vec3 aim() {
        return target != null && target.isAlive() ? target.position() : at;
    }

    /** Where the bug walks: the aim point, or {@link #standoff} short of it along {@code from -> aim}. */
    public Vec3 destination(Vec3 from) {
        Vec3 aim = aim();
        if (standoff <= 0) {
            return aim;
        }
        Vec3 back = from.subtract(aim);
        double d = back.horizontalDistance();
        return d <= standoff ? from : aim.add(back.x / d * standoff, 0, back.z / d * standoff);
    }
}
