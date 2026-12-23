package com.wf.wflib.geom.api;

import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class OBBTest {

    @Test
    void closestPointStaysOnTheBoxFromEverySide() {
        OBB box = new OBB(new Vector3f(10, 5, -3), new Vector3f(1, 2, 6), new Quaternionf().rotateY((float) (Math.PI / 2)));
        near(box, new Vector3f(30, 5, -3), new Vector3f(16, 5, -3));
        near(box, new Vector3f(-10, 5, -3), new Vector3f(4, 5, -3));
        near(box, new Vector3f(10, 9, 4), new Vector3f(10, 7, -2));
        near(box, new Vector3f(10, 1, -9), new Vector3f(10, 3, -4));
        near(box, new Vector3f(12, 6, -3.5F), new Vector3f(12, 6, -3.5F));
    }

    private static void near(OBB box, Vector3f from, Vector3f expected) {
        Vector3f got = OBB.getClosestPointOBB(from, box);
        assertTrue(got.distance(expected) < 1e-4, from + " -> " + got + ", not " + expected);
    }
}
