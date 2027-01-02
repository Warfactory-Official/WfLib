package com.wf.wflib.compat.spacecore;

import com.golem.spacecore.api.ApiMath;
import com.golem.spacecore.api.gravity.Gravity;
import com.golem.spacecore.api.space.Air;
import com.golem.spacecore.api.space.Bodies;
import com.golem.spacecore.api.space.Places;

import com.wf.wflib.core.api.Surroundings;

import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

record SpaceCoreSurroundings(Level level, boolean space) implements Surroundings {

    static Surroundings of(Level level) {
        boolean space = Places.isSpace(level);
        return space || Bodies.surface(level) != null ? new SpaceCoreSurroundings(level, space) : Flat.of(level);
    }

    @Override
    public double gravity(Vec3 at) {
        return space ? Gravity.factor(level, at) : Gravity.surface(level);
    }

    @Override
    public double air(Vec3 at) {
        return Air.density(level, at);
    }

    @Override
    public double height(Vec3 at) {
        double height = Places.height(level, at);
        return Double.isNaN(height) ? at.y : height;
    }

    @Override
    public Vec3 up(Vec3 at) {
        var frame = space ? Places.frame(level, at) : null;
        return frame == null ? UP : at.subtract(ApiMath.toGame(frame.centre())).normalize();
    }
}
