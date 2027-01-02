package com.wf.wflib.tutorial;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.List;

/**
 * Compiled tutorial. Every cue carries absolute ticks (20 / s), so the scene at any time follows from the script alone;
 * {@code placements} ascend by time.
 */
public record Script(ResourceLocation id, String title, int sizeX, int sizeY, int sizeZ, int length, List<Step> steps,
                     List<Placement> placements, List<Caption> captions, List<Outline> outlines, List<Line> lines, List<Sound> sounds,
                     List<Actor> actors, CameraTrack camera) {
    /** Ticks a dropped block falls. */
    public static final int DROP = 8;
    /** Ticks a line takes to reach its end. */
    public static final int SHOT = 4;

    public record Step(String title, int start) {
    }

    /** {@code state}: block state string. */
    public record Placement(int time, int x, int y, int z, String state, @Nullable CompoundTag nbt, boolean drop) {
    }

    /** {@code at} null = subtitle. {@code key}: key mapping shown before the text. */
    public record Caption(int start, int end, String text, @Nullable Vector3f at, @Nullable String key, boolean sneak) {
    }

    public record Outline(int start, int end, Vector3f from, Vector3f to, int rgb) {
    }

    /** Grows from {@code from} over {@link #SHOT} ticks. */
    public record Line(int start, int end, Vector3f from, Vector3f to, int rgb) {
    }

    /** {@code loop}: repeats until {@code end}; else plays once from {@code start}. */
    public record Sound(int start, int end, String id, float volume, float pitch, boolean loop) {
    }

    public enum Kind {ENTITY, ITEM, MODEL}

    /** {@code value}: registry id, or .glb resource for {@link Kind#MODEL}. {@code facing}: turned to the camera. {@code ticks}: entity runs its own client tick. */
    public record Actor(Kind kind, String value, @Nullable CompoundTag nbt, int start, int end, float scale,
                        boolean facing, boolean ticks, List<Move> moves) {
        /** {@code (x, y, z, yaw)} at {@code time}. */
        public void at(double time, float[] out) {
            Move current = moves.getFirst();
            for (int i = 1; i < moves.size() && moves.get(i).start <= time; i++) {
                current = moves.get(i);
            }
            current.at(time, out);
        }

        public boolean live(double time) {
            return time >= start && time < end;
        }
    }

    /** Linear; arrays = {@code (x, y, z, yaw)}. */
    public record Move(int start, int end, float[] from, float[] to) {
        void at(double time, float[] out) {
            float t = end <= start ? 1 : (float) Math.clamp((time - start) / (end - start), 0, 1);
            for (int i = 0; i < 4; i++) {
                out[i] = from[i] + (to[i] - from[i]) * t;
            }
        }
    }

    /** Index of the step playing at {@code time}. */
    public int step(double time) {
        int at = 0;
        while (at + 1 < steps.size() && steps.get(at + 1).start <= time) {
            at++;
        }
        return at;
    }
}
