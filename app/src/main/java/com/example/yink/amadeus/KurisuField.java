package com.example.yink.amadeus;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.util.Log;

import com.live2d.demo.minimum.LAppMinimumDelegate;
import com.live2d.demo.minimum.LAppMinimumPal;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * Fullscreen pass behind the model: rare blue points, dark-gray
 * digit rows that rise, and a green shimmer grid.
 */
public final class KurisuField {
    private static final String TAG = "KurisuField";
    private static final float PHASE_WRAP = 6.2831855f;

    private int program;
    private int digits;
    private int positionLocation = -1;
    private int uvLocation = -1;
    private int resolutionLocation = -1;
    private int offsetLocation = -1;
    private int phaseLocation = -1;
    private int timeLocation = -1;
    private int digitsLocation = -1;
    private float phase;
    private float time;
    private final FloatBuffer positions;
    private final FloatBuffer uvs;

    public KurisuField() {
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
        resolutionLocation = GLES20.glGetUniformLocation(program, "uResolution");
        offsetLocation = GLES20.glGetUniformLocation(program, "uOffset");
        phaseLocation = GLES20.glGetUniformLocation(program, "uPhase");
        timeLocation = GLES20.glGetUniformLocation(program, "uTime");
        digitsLocation = GLES20.glGetUniformLocation(program, "uDigits");
        digits = createDigitTexture();
    }

    public void close() {
        if (program != 0) {
            GLES20.glDeleteProgram(program);
            program = 0;
        }
        if (digits != 0) {
            GLES20.glDeleteTextures(1, new int[]{digits}, 0);
            digits = 0;
        }
    }

    public void render(int width, int height) {
        if (program == 0 || digits == 0 || width <= 0 || height <= 0) {
            return;
        }
        float delta = LAppMinimumPal.getDeltaTime();
        phase += delta;
        if (phase >= PHASE_WRAP) {
            phase -= PHASE_WRAP;
        }
        time += delta;

        float aspect = width / (float) height;
        GLES20.glUseProgram(program);
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glUniform2f(resolutionLocation, width, height);
        GLES20.glUniform2f(
            offsetLocation,
            KurisuParallax.x * 0.035f * aspect,
            KurisuParallax.y * 0.008f
        );
        GLES20.glUniform1f(phaseLocation, phase);
        GLES20.glUniform1f(timeLocation, time);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, digits);
        GLES20.glUniform1i(digitsLocation, 0);

        GLES20.glEnableVertexAttribArray(positionLocation);
        GLES20.glEnableVertexAttribArray(uvLocation);
        positions.position(0);
        uvs.position(0);
        GLES20.glVertexAttribPointer(positionLocation, 2, GLES20.GL_FLOAT, false, 0, positions);
        GLES20.glVertexAttribPointer(uvLocation, 2, GLES20.GL_FLOAT, false, 0, uvs);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_FAN, 0, 4);

        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
    }

    private int createProgram() {
        int vertex = compile(GLES20.GL_VERTEX_SHADER, "Shaders/VertField.vert");
        int fragment = compile(GLES20.GL_FRAGMENT_SHADER, "Shaders/FragField.frag");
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

    private int createDigitTexture() {
        int count = 10;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.WHITE);
        paint.setTypeface(Typeface.createFromAsset(
            LAppMinimumDelegate.getInstance().getActivity().getAssets(),
            "fonts/TerminessNerdFontMono-Regular.ttf"
        ));
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTextSize(128f);
        float advance = paint.measureText("0");
        Paint.FontMetrics metrics = paint.getFontMetrics();
        int cellW = Math.max(1, Math.round(advance));
        int cellH = Math.max(1, Math.round(metrics.descent - metrics.ascent));
        Bitmap bitmap = Bitmap.createBitmap(cellW * count, cellH, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        float baseline = -metrics.ascent;
        for (int i = 0; i < count; i++) {
            canvas.drawText(String.valueOf(i), i * cellW, baseline, paint);
        }

        int[] id = new int[1];
        GLES20.glGenTextures(1, id, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id[0]);
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        bitmap.recycle();
        return id[0];
    }

    private static FloatBuffer buffer(float[] values) {
        ByteBuffer bytes = ByteBuffer.allocateDirect(values.length * 4);
        bytes.order(ByteOrder.nativeOrder());
        FloatBuffer buffer = bytes.asFloatBuffer();
        buffer.put(values);
        buffer.position(0);
        return buffer;
    }
}
