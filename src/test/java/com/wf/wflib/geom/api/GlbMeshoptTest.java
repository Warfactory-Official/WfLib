package com.wf.wflib.geom.api;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GlbMeshoptTest {
    private static Glb read(String name) throws IOException {
        try (InputStream in = GlbMeshoptTest.class.getResourceAsStream("/meshopt/" + name)) {
            return Glb.read(in.readAllBytes(), (uri, location) -> new byte[0]);
        }
    }

    @Test
    void floatPositionsOfAGltfpackMesh() throws IOException {
        Glb glb = read("atacr.glb");
        JsonObject primitive = Glb.array(glb.json(), "meshes").get(0).getAsJsonObject()
                .getAsJsonArray("primitives").get(0).getAsJsonObject();
        int position = primitive.getAsJsonObject("attributes").get("POSITION").getAsInt();
        float[] positions = glb.floats(position, 3);
        assertEquals(glb.accessor(position).get("count").getAsInt() * 3, positions.length);
        for (float v : positions) {
            assertTrue(Math.abs(v) < 10f, "position " + v);
        }
    }

    @Test
    void quantizedRotationsComeBackAsUnitQuaternions() throws IOException {
        Glb glb = read("charge_motion.glb");
        int checked = 0;
        for (var animation : Glb.array(glb.json(), "animations")) {
            for (var channel : animation.getAsJsonObject().getAsJsonArray("channels")) {
                JsonObject c = channel.getAsJsonObject();
                if (!"rotation".equals(c.getAsJsonObject("target").get("path").getAsString())) {
                    continue;
                }
                int output = animation.getAsJsonObject().getAsJsonArray("samplers")
                        .get(c.get("sampler").getAsInt()).getAsJsonObject().get("output").getAsInt();
                float[] q = glb.floats(output, 4);
                for (int i = 0; i + 3 < q.length; i += 4) {
                    float length = (float) Math.sqrt(q[i] * q[i] + q[i + 1] * q[i + 1] + q[i + 2] * q[i + 2] + q[i + 3] * q[i + 3]);
                    assertEquals(1f, length, 2e-3f);
                }
                checked++;
            }
        }
        assertTrue(checked > 0);
    }
}
