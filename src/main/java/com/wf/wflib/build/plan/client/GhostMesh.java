package com.wf.wflib.build.plan.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.wf.wflib.build.api.Blueprint;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.FastColor;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Faces of a building as one buffer; past {@link #MAX_QUADS} in ever larger cubes. */
final class GhostMesh {

    private static final int MAX_QUADS = 600_000;
    private static final Direction[] SIDES = Direction.values();
    private static final int LOOSE = SIDES.length;
    /** x y z u v */
    private static final int VERTEX = 5;

    /** Per palette entry and side, plus those no neighbour hides. */
    private final float[][][] corners;
    private final int[][][] colors;
    private final TextureAtlasSprite[] sprites;
    private final boolean[] solid;
    private final Blueprint building;

    private GhostMesh(Blueprint building, int[] tints) {
        this.building = building;
        int kinds = building.palette().size();
        corners = new float[kinds][LOOSE + 1][];
        colors = new int[kinds][LOOSE + 1][];
        sprites = new TextureAtlasSprite[kinds];
        solid = new boolean[kinds];
        for (int kind = 1; kind < kinds; kind++) {
            model(kind, building.palette().get(kind), tints[kind]);
        }
    }

    /** Render thread: colour lookups read the level. */
    static int[] tints(Blueprint building, BlockPos at) {
        Minecraft mc = Minecraft.getInstance();
        return building.palette().stream().mapToInt(state -> state.isAir() ? -1 : mc.getBlockColors().getColor(state, mc.level, at, 0)).toArray();
    }

    /** Null: nothing to show. The caller owns {@code memory}. */
    @Nullable
    static MeshData build(Blueprint building, int[] tints, ByteBufferBuilder memory) {
        GhostMesh mesh = new GhostMesh(building, tints);
        BufferBuilder out = new BufferBuilder(memory, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        if (mesh.blocks(null) <= MAX_QUADS) {
            mesh.blocks(out);
        } else {
            int step = 2;
            while (mesh.cubes(step, null) > MAX_QUADS) {
                step *= 2;
            }
            mesh.cubes(step, out);
        }
        return out.build();
    }

    private void model(int kind, BlockState state, int tint) {
        BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        sprites[kind] = model.getParticleIcon(ModelData.EMPTY);
        solid[kind] = state.isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        if (state.getRenderShape() != RenderShape.MODEL) {
            VoxelShape shape = state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            AABB box = shape.isEmpty() ? new AABB(0.25, 0, 0.25, 0.75, 0.5, 0.75) : shape.bounds();
            for (Direction side : SIDES) {
                corners[kind][side.ordinal()] = new float[0];
                colors[kind][side.ordinal()] = new int[0];
            }
            float[] all = new float[SIDES.length * 4 * VERTEX];
            int[] shades = new int[SIDES.length];
            for (Direction side : SIDES) {
                System.arraycopy(face(side, box, sprites[kind]), 0, all, side.ordinal() * 4 * VERTEX, 4 * VERTEX);
                shades[side.ordinal()] = shade(side, -1);
            }
            corners[kind][LOOSE] = all;
            colors[kind][LOOSE] = shades;
            return;
        }
        RandomSource random = RandomSource.create(42);
        for (int side = 0; side <= LOOSE; side++) {
            random.setSeed(42);
            List<BakedQuad> quads = new ArrayList<>(model.getQuads(state, side == LOOSE ? null : SIDES[side], random, ModelData.EMPTY, null));
            float[] points = new float[quads.size() * 4 * VERTEX];
            int[] shades = new int[quads.size()];
            for (int q = 0; q < shades.length; q++) {
                BakedQuad quad = quads.get(q);
                int[] data = quad.getVertices();
                int stride = data.length / 4;
                for (int v = 0; v < 4; v++) {
                    int to = (q * 4 + v) * VERTEX;
                    for (int c = 0; c < 3; c++) {
                        points[to + c] = Float.intBitsToFloat(data[v * stride + c]);
                    }
                    points[to + 3] = Float.intBitsToFloat(data[v * stride + 4]);
                    points[to + 4] = Float.intBitsToFloat(data[v * stride + 5]);
                }
                int ink = quad.isTinted() ? tint : -1;
                shades[q] = quad.isShade() ? shade(quad.getDirection(), ink) : 0xFF000000 | ink;
            }
            corners[kind][side] = points;
            colors[kind][side] = shades;
        }
    }

    private int blocks(@Nullable BufferBuilder out) {
        int[] cells = building.cells();
        int count = 0;
        int width = building.size().getX();
        int depth = building.size().getZ();
        int at = 0;
        for (int y = 0; y < building.size().getY(); y++) {
            for (int z = 0; z < depth; z++) {
                for (int x = 0; x < width; x++, at++) {
                    int kind = cells[at];
                    if (kind == 0) {
                        continue;
                    }
                    for (int side = 0; side <= LOOSE; side++) {
                        int quads = colors[kind][side].length;
                        if (quads == 0 || side < LOOSE && hidden(kind, SIDES[side], x, y, z)) {
                            continue;
                        }
                        count += quads;
                        if (out != null) {
                            add(out, corners[kind][side], colors[kind][side], x, y, z);
                        } else if (count > MAX_QUADS) {
                            return count;
                        }
                    }
                }
            }
        }
        return count;
    }

    private boolean hidden(int kind, Direction side, int x, int y, int z) {
        int nx = x + side.getStepX();
        int ny = y + side.getStepY();
        int nz = z + side.getStepZ();
        if (!building.contains(nx, ny, nz)) {
            return false;
        }
        int other = building.cells()[building.index(nx, ny, nz)];
        return other != 0 && (solid[other] || building.palette().get(kind).skipRendering(building.palette().get(other), side));
    }

    private int cubes(int step, @Nullable BufferBuilder out) {
        int wide = Math.ceilDiv(building.size().getX(), step);
        int high = Math.ceilDiv(building.size().getY(), step);
        int deep = Math.ceilDiv(building.size().getZ(), step);
        int[] kinds = new int[wide * high * deep];
        int at = 0;
        for (int y = 0; y < building.size().getY(); y++) {
            for (int z = 0; z < building.size().getZ(); z++) {
                int row = (y / step * deep + z / step) * wide;
                for (int x = 0; x < building.size().getX(); x++, at++) {
                    if (building.cells()[at] != 0) {
                        kinds[row + x / step] = building.cells()[at];
                    }
                }
            }
        }
        AABB box = new AABB(0, 0, 0, step, step, step);
        int count = 0;
        for (int y = 0; y < high; y++) {
            for (int z = 0; z < deep; z++) {
                for (int x = 0; x < wide; x++) {
                    int kind = kinds[(y * deep + z) * wide + x];
                    if (kind == 0) {
                        continue;
                    }
                    for (Direction side : SIDES) {
                        int nx = x + side.getStepX();
                        int ny = y + side.getStepY();
                        int nz = z + side.getStepZ();
                        if (nx >= 0 && ny >= 0 && nz >= 0 && nx < wide && ny < high && nz < deep && kinds[(ny * deep + nz) * wide + nx] != 0) {
                            continue;
                        }
                        count++;
                        if (out != null) {
                            add(out, face(side, box, sprites[kind]), new int[]{shade(side, -1)}, x * step, y * step, z * step);
                        }
                    }
                }
            }
        }
        return count;
    }

    private static void add(BufferBuilder out, float[] points, int[] shades, int x, int y, int z) {
        for (int v = 0; v < shades.length * 4; v++) {
            int i = v * VERTEX;
            out.addVertex(points[i] + x, points[i + 1] + y, points[i + 2] + z).setUv(points[i + 3], points[i + 4]).setColor(shades[v / 4]);
        }
    }

    /** Counter-clockwise from outside, the whole sprite on it. */
    private static float[] face(Direction side, AABB box, TextureAtlasSprite sprite) {
        float x0 = (float) box.minX, y0 = (float) box.minY, z0 = (float) box.minZ;
        float x1 = (float) box.maxX, y1 = (float) box.maxY, z1 = (float) box.maxZ;
        float u0 = sprite.getU0(), u1 = sprite.getU1(), v0 = sprite.getV0(), v1 = sprite.getV1();
        return switch (side) {
            case DOWN -> new float[]{x0, y0, z1, u0, v0, x0, y0, z0, u0, v1, x1, y0, z0, u1, v1, x1, y0, z1, u1, v0};
            case UP -> new float[]{x0, y1, z0, u0, v0, x0, y1, z1, u0, v1, x1, y1, z1, u1, v1, x1, y1, z0, u1, v0};
            case NORTH -> new float[]{x1, y1, z0, u0, v0, x1, y0, z0, u0, v1, x0, y0, z0, u1, v1, x0, y1, z0, u1, v0};
            case SOUTH -> new float[]{x0, y1, z1, u0, v0, x0, y0, z1, u0, v1, x1, y0, z1, u1, v1, x1, y1, z1, u1, v0};
            case WEST -> new float[]{x0, y1, z0, u0, v0, x0, y0, z0, u0, v1, x0, y0, z1, u1, v1, x0, y1, z1, u1, v0};
            case EAST -> new float[]{x1, y1, z1, u0, v0, x1, y0, z1, u0, v1, x1, y0, z0, u1, v1, x1, y1, z0, u1, v0};
        };
    }

    private static int shade(Direction side, int rgb) {
        float light = switch (side) {
            case DOWN -> 0.5F;
            case UP -> 1;
            case NORTH, SOUTH -> 0.8F;
            case WEST, EAST -> 0.6F;
        };
        return FastColor.ARGB32.color(255, (int) ((rgb >> 16 & 255) * light), (int) ((rgb >> 8 & 255) * light), (int) ((rgb & 255) * light));
    }
}
