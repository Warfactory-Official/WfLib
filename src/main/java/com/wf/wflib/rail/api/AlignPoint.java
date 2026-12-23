package com.wf.wflib.rail.api;

import net.minecraft.network.FriendlyByteBuf;

/**
 * One point of intersection: where two straights would meet if the line did not turn, and the radius of
 * the curve that cuts the corner.
 *
 * <p>This, and not a control point, is what a player edits. A PI has a position they chose and a radius
 * with a consequence they understand, and moving one only disturbs the two curves either side of it.
 * A chain of Bezier handles has neither property.</p>
 *
 * @param x world X of the intersection
 * @param z world Z of the intersection
 * @param radius curve radius in blocks; ignored at the first and last PI, which cannot turn
 * @param height track height where the line passes closest to the PI; {@link #GROUND} = whatever suits the terrain
 */
public record AlignPoint(double x, double z, double radius, double height) {

    public static final double GROUND = Double.NaN;

    public AlignPoint(double x, double z, double radius) {
        this(x, z, radius, GROUND);
    }

    public boolean hasHeight() {
        return !Double.isNaN(this.height);
    }

    public AlignPoint withHeight(double height) {
        return new AlignPoint(this.x, this.z, this.radius, height);
    }

    public static AlignPoint read(FriendlyByteBuf buf) {
        return new AlignPoint(buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat());
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeDouble(this.x);
        buf.writeDouble(this.z);
        buf.writeFloat((float) this.radius);
        buf.writeFloat((float) this.height);
    }

    public AlignPoint withPos(double x, double z) {
        return new AlignPoint(x, z, this.radius, this.height);
    }

    public AlignPoint withRadius(double radius) {
        return new AlignPoint(this.x, this.z, radius, this.height);
    }

    public double distanceTo(AlignPoint other) {
        double dx = other.x - this.x;
        double dz = other.z - this.z;
        return Math.sqrt(dx * dx + dz * dz);
    }
}
