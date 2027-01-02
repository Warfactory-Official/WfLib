package com.wf.wflib.tutorial;

/** Player state of one tutorial: clock, speed, the viewer's own camera offset. */
public final class Playback {
    private static final float[] SPEEDS = {1, 1.5f, 2, 0.5f};
    /** "Previous" within this many ticks of a step's start goes to the step before. */
    private static final int STEP_BACK = 20;
    private static final float MAX_PITCH = 60;

    private final Script script;
    private double time;
    private double jumpedTo;
    private int jumps;
    private boolean started;
    private boolean playing;
    private boolean scrubbing;
    private int speed;
    private float yaw;
    private float pitch;
    private float zoom = 1;

    public Playback(Script script) {
        this.script = script;
    }

    public Script script() {
        return script;
    }

    public double time() {
        return time;
    }

    /** Tick the scene shows: the finished build until first played. */
    public double shown() {
        return started ? time : script.length();
    }

    public boolean started() {
        return started;
    }

    public boolean playing() {
        return playing;
    }

    public boolean ended() {
        return started && time >= script.length();
    }

    public float speed() {
        return SPEEDS[speed];
    }

    public void nextSpeed() {
        speed = (speed + 1) % SPEEDS.length;
    }

    public void toggle() {
        if (!playing && (ended() || !started)) {
            jump(0);
        }
        started = true;
        playing = !playing;
    }

    public void pause() {
        playing = false;
    }

    public void seek(double to) {
        started = true;
        jump(Math.clamp(to, 0, script.length()));
    }

    private void jump(double to) {
        time = to;
        jumpedTo = to;
        jumps++;
    }

    /** Changes with every discontinuity of the clock; {@link #jumpedTo} = where the last one went. */
    public int jumps() {
        return jumps;
    }

    public double jumpedTo() {
        return jumpedTo;
    }

    /** Clock advancing now. */
    public boolean running() {
        return playing && !scrubbing;
    }

    /** Clock held while the bar is dragged. */
    public void scrub(boolean on) {
        scrubbing = on;
    }

    public void step(int direction) {
        if (!started) {
            seek(0);
            return;
        }
        int at = script.step(time);
        if (direction > 0) {
            seek(at + 1 < script.steps().size() ? script.steps().get(at + 1).start() : script.length());
        } else {
            boolean inside = time - script.steps().get(at).start() > STEP_BACK;
            seek(script.steps().get(inside ? at : Math.max(0, at - 1)).start());
        }
    }

    public void advance(double seconds) {
        if (running()) {
            time = Math.min(script.length(), time + seconds * 20 * speed());
            playing = time < script.length();
        }
    }

    public void orbit(float yawBy, float pitchBy) {
        yaw += yawBy;
        pitch = Math.clamp(pitch + pitchBy, -MAX_PITCH, MAX_PITCH);
    }

    public void zoomBy(float factor) {
        zoom = Math.clamp(zoom * factor, 0.5f, 4);
    }

    public void recentre() {
        yaw = 0;
        pitch = 0;
        zoom = 1;
    }

    public boolean moved() {
        return yaw != 0 || pitch != 0 || zoom != 1;
    }

    /** Scripted view plus the viewer's offset. */
    public void view(float[] out) {
        script.camera().at(shown(), out);
        out[CameraTrack.YAW] += yaw;
        out[CameraTrack.PITCH] = Math.clamp(out[CameraTrack.PITCH] + pitch, -85, 85);
        out[CameraTrack.ZOOM] *= zoom;
    }
}
