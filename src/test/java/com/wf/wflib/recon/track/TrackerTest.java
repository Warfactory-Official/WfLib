package com.wf.wflib.recon.track;

import com.wf.wflib.core.api.Ground;
import com.wf.wflib.recon.api.Band;
import com.wf.wflib.recon.api.ContactClass;
import com.wf.wflib.recon.api.Plot;
import com.wf.wflib.recon.api.Track;
import com.wf.wflib.recon.api.TrackPicture;
import com.wf.wflib.recon.api.TrackQuality;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TrackerTest {

    @Test
    void fastTargetAssociatesAcrossSweeps() {
        Tracker tracker = new Tracker();
        tracker.update(Ground.FLAT, List.of(plot(10_000.0, 0L)), 0L);
        tracker.update(Ground.FLAT, List.of(plot(9_760.0, 20L)), 20L);
        TrackPicture picture = tracker.publish(20L);
        assertEquals(1, picture.tracks().size());
        Track track = picture.tracks().get(0);
        assertEquals(TrackQuality.CONFIRMED, track.quality());
        assertEquals(-12.0, track.vx(), 1.0E-9);
        assertEquals(9_760.0, track.predictedX(20L), 1.0E-9);
    }

    private static Plot plot(double x, long gameTime) {
        return Plot.single(Band.RADAR, x, 300.0, 0.0, -1.0, 0.0,
                4.0, 2.0, 1.0f, ContactClass.UNKNOWN, false, 0, gameTime);
    }
}
