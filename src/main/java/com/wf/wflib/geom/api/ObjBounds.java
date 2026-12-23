package com.wf.wflib.geom.api;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import com.wf.wflib.platform.ids.Ids;

/**
 * Reads the bounding-box size of a Wavefront {@code .obj} bundled in the mod jar by scanning its vertex lines for
 * the min/max X/Y/Z.
 */
public final class ObjBounds {

    private ObjBounds() {
    }

    /**
     * Scans the obj at the given jar resource path for its axis-aligned bounds.
     */
    public static Bounds bounds(String jarResourcePath) {
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
        boolean any = false;

        try (InputStream in = JarResources.open(jarResourcePath)) {
            if (in == null) return Bounds.EMPTY;
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) {
                // Geometric vertices
                if (line.length() < 2 || line.charAt(0) != 'v' || line.charAt(1) != ' ') continue;
                String[] tok = line.trim().split("\\s+");
                if (tok.length < 4) continue;
                try {
                    double x = Double.parseDouble(tok[1]);
                    double y = Double.parseDouble(tok[2]);
                    double z = Double.parseDouble(tok[3]);
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y);
                    maxY = Math.max(maxY, y);
                    minZ = Math.min(minZ, z);
                    maxZ = Math.max(maxZ, z);
                    any = true;
                } catch (NumberFormatException ignored) {
                    // malformed vertex line - skip it
                }
            }
        } catch (IOException e) {
            return Bounds.EMPTY;
        }

        if (!any) return Bounds.EMPTY;
        return new Bounds(minX, minY, minZ, maxX, maxY, maxZ, true);
    }

    public static Vec3 dimensions(String jarResourcePath) {
        return bounds(jarResourcePath).size();
    }

    /**
     * @return the geometric center offset of the mesh (midpoint of its bounds), in model units.
     */
    public static Vec3 center(String jarResourcePath) {
        return bounds(jarResourcePath).center();
    }

    static double longestAxis(String jarResourcePath) {
        Vec3 d = dimensions(jarResourcePath);
        return Math.max(d.x, Math.max(d.y, d.z));
    }

    /** Mesh of a model json's obj cut at {@code y}: greatest z within {@code x +- halfWidth}; negative infinity if nothing is there. */
    public static double greatestZ(ResourceLocation modelId, double y, double x, double halfWidth) {
        String path = objResourcePath(modelId);
        double greatest = Double.NEGATIVE_INFINITY;
        try (InputStream in = path == null ? null : JarResources.open(path)) {
            if (in == null) {
                return greatest;
            }
            List<double[]> vertices = new ArrayList<>();
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                String[] tok = line.trim().split("\\s+");
                if (tok[0].equals("v")) {
                    vertices.add(new double[]{Double.parseDouble(tok[1]), Double.parseDouble(tok[2]), Double.parseDouble(tok[3])});
                } else if (tok[0].equals("f")) {
                    double[][] face = new double[tok.length - 1][];
                    for (int i = 0; i < face.length; i++) {
                        int index = Integer.parseInt(tok[i + 1].split("/")[0]);
                        face[i] = vertices.get(index < 0 ? vertices.size() + index : index - 1);
                    }
                    greatest = Math.max(greatest, greatestZ(face, y, x, halfWidth));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return greatest;
    }

    private static double greatestZ(double[][] face, double y, double x, double halfWidth) {
        double greatest = Double.NEGATIVE_INFINITY;
        double[] last = null;
        for (int i = 0; i < face.length; i++) {
            double[] a = face[i];
            double[] b = face[(i + 1) % face.length];
            if (a[1] < y == b[1] < y) {
                continue;
            }
            double t = (y - a[1]) / (b[1] - a[1]);
            double[] at = {a[0] + t * (b[0] - a[0]) - x, a[2] + t * (b[2] - a[2])};
            if (last == null) {
                last = at;
                continue;
            }
            double from = Math.max(-halfWidth, Math.min(last[0], at[0]));
            double to = Math.min(halfWidth, Math.max(last[0], at[0]));
            if (from <= to) {
                double slope = at[0] == last[0] ? 0 : (at[1] - last[1]) / (at[0] - last[0]);
                greatest = Math.max(greatest, slope == 0 ? Math.max(last[1], at[1])
                        : last[1] + Math.max((from - last[0]) * slope, (to - last[0]) * slope));
            }
            last = null;
        }
        return greatest;
    }

    /**
     * Resolves a model json's referenced obj to its jar resource path, or null if unavailable.
     */
    private static String objResourcePath(ResourceLocation modelId) {
        String jsonPath = "/assets/" + modelId.getNamespace() + "/models/" + modelId.getPath() + ".json";
        try (InputStream in = JarResources.open(jsonPath)) {
            if (in == null) return null;
            JsonObject json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonElement modelEl = json.get("model");
            if (modelEl == null) return null;
            ResourceLocation objId = Ids.parse(modelEl.getAsString());
            return "/assets/" + objId.getNamespace() + "/" + objId.getPath();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * @return the mesh bounds for a model json's referenced obj, in model units.
     */
    static Bounds boundsFromModel(ResourceLocation modelId) {
        String path = objResourcePath(modelId);
        return path == null ? Bounds.EMPTY : bounds(path);
    }

    public static Vec3 dimensionsFromModel(ResourceLocation modelId) {
        return boundsFromModel(modelId).size();
    }

    /**
     * @return the geometric center offset for a model json's referenced obj, in model units.
     */
    public static Vec3 centerFromModel(ResourceLocation modelId) {
        return boundsFromModel(modelId).center();
    }

    public static double longestAxisFromModel(ResourceLocation modelId) {
        Vec3 d = dimensionsFromModel(modelId);
        return Math.max(d.x, Math.max(d.y, d.z));
    }

    /**
     * Axis-aligned min/max of a mesh, in model units. {@code any} is false when no vertices were read.
     */
    public record Bounds(double minX, double minY, double minZ,
                         double maxX, double maxY, double maxZ, boolean any) {

        public static final Bounds EMPTY = new Bounds(0, 0, 0, 0, 0, 0, false);

        /**
         * @return per-axis size (max - min).
         */
        public Vec3 size() {
            return any ? new Vec3(maxX - minX, maxY - minY, maxZ - minZ) : Vec3.ZERO;
        }

        /**
         * @return geometric center (midpoint of min/max) in model space.
         */
        public Vec3 center() {
            return any ? new Vec3((minX + maxX) / 2.0, (minY + maxY) / 2.0, (minZ + maxZ) / 2.0) : Vec3.ZERO;
        }
    }
}
