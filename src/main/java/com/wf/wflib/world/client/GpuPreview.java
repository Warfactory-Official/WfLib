package com.wf.wflib.world.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.wf.wflib.world.preview.GpuPack;
import com.wf.wflib.world.preview.PreviewTile;

import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL32C;
import org.lwjgl.opengl.GL33C;
import org.lwjgl.opengl.GL42C;
import org.lwjgl.opengl.GL43C;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * {@code vm.comp} on the render thread: one dispatch per tile, fence + timer query, readback when signalled (no
 * stall). Touched GL state (program, SSBO bindings 0..5, generic SSBO binding) restored after every call.
 */
public final class GpuPreview implements AutoCloseable {

    private static final int STRIDE = 8;
    private static final int SAMPLES = PreviewTile.SPAN * PreviewTile.SPAN;
    public static final int MAX_INFLIGHT = 4;

    public record Result(float[] out, long gpuNanos) {}

    private record Job(int buffer, int query, long fence, Consumer<Result> done) {}

    private final GpuPack pack;
    private final int program;
    private final int[] inputs = new int[5];
    private final ArrayDeque<Integer> freeOut = new ArrayDeque<>();
    private final List<Integer> allOut = new ArrayList<>();
    private final ArrayDeque<Job> inflight = new ArrayDeque<>();
    private final int uOriginX, uOriginZ, uSpacing, uSpan, uCount, uMinY, uCellBottom, uCells, uCellHeight, uFieldY,
            uHasField, uInterp, uBlendBase, uStage;
    private boolean closed;

    public static boolean supported() {
        RenderSystem.assertOnRenderThread();
        return GL.getCapabilities().OpenGL43;
    }

    public GpuPreview(GpuPack pack) {
        RenderSystem.assertOnRenderThread();
        this.pack = pack;
        this.program = link(source(pack));
        uOriginX = loc("uOriginX");
        uOriginZ = loc("uOriginZ");
        uSpacing = loc("uSpacing");
        uSpan = loc("uSpan");
        uCount = loc("uCount");
        uMinY = loc("uMinY");
        uCellBottom = loc("uCellBottom");
        uCells = loc("uCells");
        uCellHeight = loc("uCellHeight");
        uFieldY = loc("uFieldY");
        uHasField = loc("uHasField");
        uInterp = loc("uInterp");
        uBlendBase = loc("uBlendBase");
        uStage = loc("uStage");
        int prev = GL15C.glGetInteger(GL43C.GL_SHADER_STORAGE_BUFFER_BINDING);
        inputs[0] = upload(pack.code());
        inputs[1] = upload(pack.pool());
        inputs[2] = upload(pack.nd());
        inputs[3] = upload(pack.ni());
        inputs[4] = upload(pack.perm());
        for (int i = 0; i < MAX_INFLIGHT; i++) {
            int b = GL15C.glGenBuffers();
            GL15C.glBindBuffer(GL43C.GL_SHADER_STORAGE_BUFFER, b);
            GL15C.glBufferData(GL43C.GL_SHADER_STORAGE_BUFFER, (long) SAMPLES * STRIDE * 4, GL15C.GL_STREAM_READ);
            freeOut.add(b);
            allOut.add(b);
        }
        GL15C.glBindBuffer(GL43C.GL_SHADER_STORAGE_BUFFER, prev);
    }

    private static String source(GpuPack pack) {
        try (InputStream in = GpuPreview.class.getResourceAsStream("/assets/wflib/shaders/preview/vm.comp")) {
            if (in == null) {
                throw new IllegalStateException("vm.comp missing");
            }
            String body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            return "#version 430 core\n#define MAX_REGS " + Math.max(4, pack.regs()) + "\n#define MAX_OUT "
                    + Math.max(8, pack.interpSlots()) + "\n" + body;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static int link(String src) {
        int shader = GL20C.glCreateShader(GL43C.GL_COMPUTE_SHADER);
        GL20C.glShaderSource(shader, src);
        GL20C.glCompileShader(shader);
        if (GL20C.glGetShaderi(shader, GL20C.GL_COMPILE_STATUS) == 0) {
            String log = GL20C.glGetShaderInfoLog(shader);
            GL20C.glDeleteShader(shader);
            throw new IllegalStateException("vm.comp compile: " + log);
        }
        int program = GL20C.glCreateProgram();
        GL20C.glAttachShader(program, shader);
        GL20C.glLinkProgram(program);
        GL20C.glDeleteShader(shader);
        if (GL20C.glGetProgrami(program, GL20C.GL_LINK_STATUS) == 0) {
            String log = GL20C.glGetProgramInfoLog(program);
            GL20C.glDeleteProgram(program);
            throw new IllegalStateException("vm.comp link: " + log);
        }
        return program;
    }

    private int loc(String name) {
        return GL20C.glGetUniformLocation(program, name);
    }

    private static int upload(int[] data) {
        int b = GL15C.glGenBuffers();
        GL15C.glBindBuffer(GL43C.GL_SHADER_STORAGE_BUFFER, b);
        GL15C.glBufferData(GL43C.GL_SHADER_STORAGE_BUFFER, data, GL15C.GL_STATIC_DRAW);
        return b;
    }

    private static int upload(double[] data) {
        int b = GL15C.glGenBuffers();
        GL15C.glBindBuffer(GL43C.GL_SHADER_STORAGE_BUFFER, b);
        GL15C.glBufferData(GL43C.GL_SHADER_STORAGE_BUFFER, data, GL15C.GL_STATIC_DRAW);
        return b;
    }

    public boolean full() {
        return closed || freeOut.isEmpty();
    }

    public int inflight() {
        return inflight.size();
    }

    /** False when every output buffer is in flight. Column origin = tile origin minus one sample (apron). */
    public boolean submit(int originX, int originZ, int spacing, int minY, int height, int cellHeight, int fieldY,
            Consumer<Result> done) {
        RenderSystem.assertOnRenderThread();
        if (closed || freeOut.isEmpty()) {
            return false;
        }
        int out = freeOut.poll();
        int prevProgram = GL15C.glGetInteger(GL20C.GL_CURRENT_PROGRAM);
        int prevGeneric = GL15C.glGetInteger(GL43C.GL_SHADER_STORAGE_BUFFER_BINDING);
        int[] prevBase = new int[6];
        for (int i = 0; i < 6; i++) {
            prevBase[i] = GL30C.glGetIntegeri(GL43C.GL_SHADER_STORAGE_BUFFER_BINDING, i);
        }
        GlStateManager._glUseProgram(program);
        GL20C.glUniform1i(uOriginX, originX);
        GL20C.glUniform1i(uOriginZ, originZ);
        GL20C.glUniform1i(uSpacing, spacing);
        GL20C.glUniform1i(uSpan, PreviewTile.SPAN);
        GL20C.glUniform1i(uCount, SAMPLES);
        GL20C.glUniform1i(uMinY, minY);
        int bottom = Math.floorDiv(minY, cellHeight);
        GL20C.glUniform1i(uCellBottom, bottom);
        GL20C.glUniform1i(uCells, Math.floorDiv(height, cellHeight));
        GL20C.glUniform1i(uCellHeight, cellHeight);
        GL20C.glUniform1i(uFieldY, fieldY);
        GL20C.glUniform1i(uHasField, pack.hasField() ? 1 : 0);
        GL20C.glUniform1i(uInterp, pack.interpSlots());
        GL20C.glUniform1i(uBlendBase, pack.blendBase());
        int[] stages = new int[10];
        for (int s = 0; s < 5; s++) {
            stages[2 * s] = pack.start()[s];
            stages[2 * s + 1] = pack.end()[s];
        }
        GL20C.glUniform2iv(uStage, stages);
        for (int i = 0; i < 5; i++) {
            GL30C.glBindBufferBase(GL43C.GL_SHADER_STORAGE_BUFFER, i, inputs[i]);
        }
        GL30C.glBindBufferBase(GL43C.GL_SHADER_STORAGE_BUFFER, 5, out);
        int query = GL15C.glGenQueries();
        GL15C.glBeginQuery(GL33C.GL_TIME_ELAPSED, query);
        GL43C.glDispatchCompute((SAMPLES + 63) / 64, 1, 1);
        GL15C.glEndQuery(GL33C.GL_TIME_ELAPSED);
        GL42C.glMemoryBarrier(GL42C.GL_BUFFER_UPDATE_BARRIER_BIT);
        long fence = GL32C.glFenceSync(GL32C.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        GL15C.glFlush();
        for (int i = 0; i < 6; i++) {
            GL30C.glBindBufferBase(GL43C.GL_SHADER_STORAGE_BUFFER, i, prevBase[i]);
        }
        GL15C.glBindBuffer(GL43C.GL_SHADER_STORAGE_BUFFER, prevGeneric);
        GlStateManager._glUseProgram(prevProgram);
        inflight.add(new Job(out, query, fence, done));
        return true;
    }

    /** Completes signalled jobs in submission order. */
    public void poll() {
        RenderSystem.assertOnRenderThread();
        while (!inflight.isEmpty()) {
            Job job = inflight.peek();
            int status = GL32C.glClientWaitSync(job.fence, 0, 0L);
            if (status != GL32C.GL_ALREADY_SIGNALED && status != GL32C.GL_CONDITION_SATISFIED) {
                return;
            }
            inflight.poll();
            GL32C.glDeleteSync(job.fence);
            long nanos = GL33C.glGetQueryObjecti64(job.query, GL15C.GL_QUERY_RESULT);
            GL15C.glDeleteQueries(job.query);
            int prev = GL15C.glGetInteger(GL43C.GL_SHADER_STORAGE_BUFFER_BINDING);
            GL15C.glBindBuffer(GL43C.GL_SHADER_STORAGE_BUFFER, job.buffer);
            FloatBuffer buf = MemoryUtil.memAllocFloat(SAMPLES * STRIDE);
            try {
                GL15C.glGetBufferSubData(GL43C.GL_SHADER_STORAGE_BUFFER, 0, buf);
                float[] out = new float[SAMPLES * STRIDE];
                buf.get(out);
                GL15C.glBindBuffer(GL43C.GL_SHADER_STORAGE_BUFFER, prev);
                freeOut.add(job.buffer);
                job.done.accept(new Result(out, nanos));
            } finally {
                MemoryUtil.memFree(buf);
            }
        }
    }

    @Override
    public void close() {
        RenderSystem.assertOnRenderThread();
        if (closed) {
            return;
        }
        closed = true;
        for (Job job : inflight) {
            GL32C.glClientWaitSync(job.fence, GL32C.GL_SYNC_FLUSH_COMMANDS_BIT, 5_000_000_000L);
            GL32C.glDeleteSync(job.fence);
            GL15C.glDeleteQueries(job.query);
        }
        inflight.clear();
        for (int b : inputs) {
            GL15C.glDeleteBuffers(b);
        }
        allOut.forEach(GL15C::glDeleteBuffers);
        GL20C.glDeleteProgram(program);
    }
}
