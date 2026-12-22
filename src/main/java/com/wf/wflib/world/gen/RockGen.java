package com.wf.wflib.world.gen;

import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import com.wf.wflib.world.api.Dj;

/** Go rocklayers.go emission half; evaluation lives in wflib {@code RockLayers}. */
final class RockGen {

    private RockGen() {}

    /** Dither height under a layer top, as vanilla deepslate's. */
    static final int DEEPROCK_BLEND = 8;
    /** Vanilla deepslate gradient top. */
    static final int DEEPSLATE_FLOOR_Y = 8;
    static final int ORE_DEEPROCK_Y = -32, ORE_DEEPSLATE_Y = 8, ORE_SURFACE_Y = 120;
    static final String SURFACE_PATH = "surface";
    static final String ROCK_LAYERS_NAME = "overworld";

    /** Smooth terrain surface y = sloped_cheese zero crossing; caves, 3D noise ignored. */
    static JsonObject surfaceField(WfConfig c) {
        return Dj.add(Dj.mul("lithosphere:topography_final", Relief.BLOCKS_PER_TOPO), Relief.TOPO_Y0 + c.lift());
    }

    static JsonObject json(WfConfig c) {
        return Dj.obj("dimension", "minecraft:overworld", "surface", c.namespace + ":" + SURFACE_PATH, "blend",
                DEEPROCK_BLEND,
                "deeprock", Dj.obj("depth", c.deeprockDepth, "floor", c.deeprockFloor),
                "deepslate", Dj.obj("depth", c.deepslateDepth, "floor", DEEPSLATE_FLOOR_Y),
                "ore_frame", Dj.obj("deeprock", ORE_DEEPROCK_Y, "deepslate", ORE_DEEPSLATE_Y, "surface", ORE_SURFACE_Y));
    }

    static JsonObject condition(WfConfig c, String layer, String randomName) {
        return Dj.obj("type", "wflib:rock_layer", "layers", c.namespace + ":" + ROCK_LAYERS_NAME, "layer", layer,
                "random_name", randomName);
    }

    static List<String> validate(WfConfig c) {
        List<String> p = new ArrayList<>();
        if (c.deeprockFloor == null) {
            if (c.deeprockDepth != null) {
                p.add("deeprock_depth set without deeprock_floor");
            }
            return p;
        }
        int f = c.deeprockFloor;
        if (f - DEEPROCK_BLEND < Overrides.WORLD_MIN_Y || f > DEEPSLATE_FLOOR_Y - DEEPROCK_BLEND) {
            p.add(String.format("deeprock_floor %d must be in [%d, %d]: blend above bedrock, below deepslate", f,
                    Overrides.WORLD_MIN_Y + DEEPROCK_BLEND, DEEPSLATE_FLOOR_Y - DEEPROCK_BLEND));
        }
        if (c.deeprockDepth == null) {
            return p;
        }
        int d = c.deeprockDepth;
        if (c.deepslateDepth < DEEPROCK_BLEND || d < c.deepslateDepth + DEEPROCK_BLEND) {
            p.add(String.format("need %d <= deepslate_depth %d <= deeprock_depth %d - %d", DEEPROCK_BLEND,
                    c.deepslateDepth, d, DEEPROCK_BLEND));
        }
        return p;
    }
}
