package com.wf.wflib.recon.event;

import com.wf.wflib.core.api.Turn;
import com.wf.wflib.core.api.Ground;
import com.wf.wflib.core.api.WorldThread;
import com.wf.wflib.recon.api.Band;
import com.wf.wflib.recon.api.ContactClass;
import com.wf.wflib.recon.api.Plot;
import com.wf.wflib.recon.fuse.CrossFix;
import com.wf.wflib.recon.propagate.SeismicPropagator;
import com.wf.wflib.recon.api.ReconTerrain;
import com.wf.wflib.recon.api.SensorSnapshot;

import java.util.ArrayList;
import java.util.List;
import com.wf.wflib.recon.api.BlastEvent;
import com.wf.wflib.recon.api.SeismicEvents;
import com.wf.wflib.recon.api.SeismicFix;

/** Every geophone on a network reading its trace, and what the network concludes from all of them at once. */
public final class SeismicEventPass {

    /** Blocks past which a station does not do the arithmetic at all. */
    private static final double MAX_REACH_SQ = SeismicEvents.MAX_REACH * SeismicEvents.MAX_REACH;

    private SeismicEventPass() {
    }

    /** One station's ear, as everything the pass needs and nothing else. */
    public record Ear(SensorSnapshot sensor, ReconTerrain terrain) {
    }

    /**
     * @param ears the seismic sensors sweeping this pass, already routed and weather-corrected
     * @param blasts every blast still readable in this dimension
     * @return one fix per event anybody heard, in the order the events happened
     */
    public static List<SeismicFix> run(Ground ground, List<Ear> ears, List<BlastEvent> blasts, long gameTime) {
        WorldThread.assertOff("recon seismic event pass");
        if (ears.isEmpty() || blasts.isEmpty()) {
            return List.of();
        }
        List<SeismicFix> out = new ArrayList<>();
        for (int b = 0; b < blasts.size(); b++) {
            SeismicFix fix = fix(ground, ears, blasts.get(b), gameTime);
            if (fix != null) {
                out.add(fix);
            }
        }
        return List.copyOf(out);
    }

    /**
     * @return what the net makes of one blast, or null if nothing heard it.
     */
    private static SeismicFix fix(Ground ground, List<Ear> ears, BlastEvent blast, long gameTime) {
        List<Plot> plots = new ArrayList<>(ears.size());
        SeismicPropagator.Look best = null;
        SensorSnapshot bestEar = null;

        for (int i = 0; i < ears.size(); i++) {
            SensorSnapshot sensor = ears.get(i).sensor();
            if (sensor.spec().band() != Band.SEISMIC) {
                continue;
            }
            Turn t = ground.view(sensor.x(), sensor.z(), blast.x(), blast.z());
            double bx = t.x(blast.x(), blast.z());
            double bz = t.z(blast.x(), blast.z());
            if (sensor.distanceSqTo(bx, blast.y(), bz) > MAX_REACH_SQ) {
                continue;
            }
            SeismicPropagator.Look look = SeismicPropagator.INSTANCE.hear(sensor, ears.get(i).terrain(),
                    bx, blast.y(), bz, blast.energy());
            if (look.snr() < 1.0) {
                continue;
            }
            Plot plot = SeismicPropagator.INSTANCE.plot(sensor, bx, blast.y(), bz, look,
                            ContactClass.UNKNOWN,
                            sensor.sensorId() * 0x9E3779B97F4A7C15L ^ blast.id(), gameTime)
                    .degraded(sensor.linkErrorScale());
            plots.add(plot.turned(ground.leaving(sensor.x(), sensor.z(), plot.x(), plot.z())));
            if (best == null || look.snr() > best.snr()) {
                best = look;
                bestEar = sensor;
            }
        }
        if (plots.isEmpty()) {
            return null;
        }

        Plot fused = CrossFix.intersect(ground, plots);
        double error = fused.errorRadius();
        double dy = bestEar.eyeY() - fused.y();
        double range = Math.sqrt(ground.horizontalSq(bestEar.x(), bestEar.z(), fused.x(), fused.z()) + dy * dy);
        double energy = SeismicPropagator.energyAt(best, range);
        double high = SeismicPropagator.energyAt(best, range + error);
        double low = SeismicPropagator.energyAt(best, Math.max(1.0, range - error));
        return new SeismicFix(blast.id(), fused.x(), fused.y(), fused.z(), error,
                energy, Math.max(high - energy, energy - low), plots.size(), Band.SEISMIC,
                blast.subsurface(), gameTime);
    }
}
