package com.example.yink.amadeus;

import android.opengl.GLES20;
import android.util.Log;

import com.live2d.demo.minimum.LAppMinimumPal;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * Draws the finished frame through a CRT and tape pass:
 * scanlines, white noise, a soft blur, and color fringing at the edges.
 */
public final class KurisuScreen {
    private static final String TAG = "KurisuScreen";

    private int program;
    private int framebuffer;
    private int color;
    private int depth;
    private int width;
    private int height;
    private int savedFramebuffer;
    private final int[] savedViewport = new int[4];
    private boolean capturing;
    private float time;

    private int positionLocation = -1;
    private int uvLocation = -1;
    private int sceneLocation = -1;
    private int resolutionLocation = -1;
    private int timeLocation = -1;
    private final FloatBuffer positions;
    private final FloatBuffer uvs;

    public KurisuScreen() {
        positions = buffer(new float[]{
            1f, 1f,
            -1f, 1f,
            -1f, -1f,
            1f, -1f
        });
        uvs = buffer(new float[]{
            1f, 1f,
            0f, 1f,
            0f, 0f,
            1f, 0f
        });
        program = createProgram();
        if (program == 0) {
            return;
        }
        positionLocation = GLES20.glGetAttribLocation(program, "position");
        uvLocation = GLES20.glGetAttribLocation(program, "uv");
        sceneLocation = GLES20.glGetUniformLocation(program, "uScene");
        resolutionLocation = GLES20.glGetUniformLocation(program, "uResolution");
        timeLocation = GLES20.glGetUniformLocation(program, "uTime");
    }

    public void close() {
        capturing = false;
        releaseTarget();
        if (program != 0) {
            GLES20.glDeleteProgram(program);
            program = 0;
        }
    }

    public boolean begin(int targetWidth, int targetHeight) {
        capturing = false;
        if (program == 0 || targetWidth <= 0 || targetHeight <= 0) {
            return false;
        }
        int[] bound = new int[1];
        GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, bound, 0);
        GLES20.glGetIntegerv(GLES20.GL_VIEWPORT, savedViewport, 0);
        savedFramebuffer = bound[0];
        if (!ensureTarget(targetWidth, targetHeight)) {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, savedFramebuffer);
            return false;
        }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffer);
        GLES20.glViewport(0, 0, width, height);
        GLES20.glClearColor(0f, 0f, 0f, 1f);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        capturing = true;
        return true;
    }

    public void end() {
        if (!capturing) {
            return;
        }
        capturing = false;
        time += LAppMinimumPal.getDeltaTime();
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, savedFramebuffer);
        GLES20.glViewport(savedViewport[0], savedViewport[1], savedViewport[2], savedViewport[3]);
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glUseProgram(program);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, color);
        GLES20.glUniform1i(sceneLocation, 0);
        GLES20.glUniform2f(resolutionLocation, width, height);
        GLES20.glUniform1f(timeLocation, time);
        GLES20.glEnableVertexAttribArray(positionLocation);
        GLES20.glEnableVertexAttribArray(uvLocation);
        positions.position(0);
        uvs.position(0);
        GLES20.glVertexAttribPointer(positionLocation, 2, GLES20.GL_FLOAT, false, 0, positions);
        GLES20.glVertexAttribPointer(uvLocation, 2, GLES20.GL_FLOAT, false, 0, uvs);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_FAN, 0, 4);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
    }

    private boolean ensureTarget(int targetWidth, int targetHeight) {
        if (framebuffer != 0 && width == targetWidth && height == targetHeight) {
            return true;
        }
        releaseTarget();
        int[] ids = new int[1];
        GLES20.glGenFramebuffers(1, ids, 0);
        framebuffer = ids[0];
        GLES20.glGenTextures(1, ids, 0);
        color = ids[0];
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, color);
        GLES20.glTexImage2D(
            GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA,
            targetWidth, targetHeight, 0,
            GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null
        );
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);

        GLES20.glGenRenderbuffers(1, ids, 0);
        depth = ids[0];
        GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, depth);
        GLES20.glRenderbufferStorage(
            GLES20.GL_RENDERBUFFER, GLES20.GL_DEPTH_COMPONENT16, targetWidth, targetHeight
        );

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffer);
        GLES20.glFramebufferTexture2D(
            GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, color, 0
        );
        GLES20.glFramebufferRenderbuffer(
            GLES20.GL_FRAMEBUFFER, GLES20.GL_DEPTH_ATTACHMENT, GLES20.GL_RENDERBUFFER, depth
        );
        int status = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER);
        if (status != GLES20.GL_FRAMEBUFFER_COMPLETE) {
            Log.e(TAG, "framebuffer incomplete: " + status);
            releaseTarget();
            return false;
        }
        width = targetWidth;
        height = targetHeight;
        return true;
    }

    private void releaseTarget() {
        if (framebuffer != 0) {
            GLES20.glDeleteFramebuffers(1, new int[]{framebuffer}, 0);
            framebuffer = 0;
        }
        if (color != 0) {
            GLES20.glDeleteTextures(1, new int[]{color}, 0);
            color = 0;
        }
        if (depth != 0) {
            GLES20.glDeleteRenderbuffers(1, new int[]{depth}, 0);
            depth = 0;
        }
        width = 0;
        height = 0;
    }

    private int createProgram() {
        int vertex = compile(GLES20.GL_VERTEX_SHADER, "Shaders/VertField.vert");
        int fragment = compile(GLES20.GL_FRAGMENT_SHADER, "Shaders/FragScreen.frag");
        if (vertex == 0 || fragment == 0) {
            return 0;
        }
        int id = GLES20.glCreateProgram();
        GLES20.glAttachShader(id, vertex);
        GLES20.glAttachShader(id, fragment);
        GLES20.glLinkProgram(id);
        GLES20.glDeleteShader(vertex);
        GLES20.glDeleteShader(fragment);
        int[] linked = new int[1];
        GLES20.glGetProgramiv(id, GLES20.GL_LINK_STATUS, linked, 0);
        if (linked[0] == 0) {
            Log.e(TAG, "link failed: " + GLES20.glGetProgramInfoLog(id));
            GLES20.glDeleteProgram(id);
            return 0;
        }
        return id;
    }

    private int compile(int type, String asset) {
        byte[] source = LAppMinimumPal.loadFileAsBytes(asset);
        if (source.length == 0) {
            Log.e(TAG, "missing shader " + asset);
            return 0;
        }
        int shader = GLES20.glCreateShader(type);
        GLES20.glShaderSource(shader, new String(source));
        GLES20.glCompileShader(shader);
        int[] compiled = new int[1];
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0);
        if (compiled[0] == 0) {
            Log.e(TAG, asset + ": " + GLES20.glGetShaderInfoLog(shader));
            GLES20.glDeleteShader(shader);
            return 0;
        }
        return shader;
    }

    private static FloatBuffer buffer(float[] values) {
        ByteBuffer bytes = ByteBuffer.allocateDirect(values.length * 4);
        bytes.order(ByteOrder.nativeOrder());
        FloatBuffer data = bytes.asFloatBuffer();
        data.put(values);
        data.position(0);
        return data;
    }
}
