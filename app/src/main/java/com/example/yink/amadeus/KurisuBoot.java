package com.example.yink.amadeus;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.util.Log;

import java.io.InputStream;
import java.util.Locale;

import com.live2d.demo.minimum.LAppMinimumDelegate;
import com.live2d.demo.minimum.LAppMinimumPal;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * Call-screen boot: the red Amadeus log on the supplied plate.
 * While the plate is fully up, the call scene stays undrawn.
 */
public final class KurisuBoot {
    private static final String TAG = "KurisuBoot";
    private static final float FADE_SECONDS = 0.45f;
    private static final float DONE_HOLD = 1.35f;
    private static final float CLOSE_DELAY = 1f;
    private static final float CHAR_SECONDS = 0.0045f;
    private static final float COUNT_SECONDS = 1.1f;
    private static final float LINE_GAP = 0.018f;
    private static final int MEMORY_LINE = 11;
    private static final int MEMORY_TOTAL = 32767;
    private static final String MEMORY_PREFIX = ">>Memory Initialize ";
    private static final String MEMORY_SUFFIX = "/32767MBytes";

    private static final String[] LINES = {
        "Amadeus System Ver.1.09.2 rev.2123",
        "",
        ">>Initalize System ... OK",
        ">>Detecting boot device ... OK",
        ">>Loading Kerner ... OK",
        ">>Detecting OS control device ... OK",
        ">>Booting...",
        ">>Processor 0 is Activate ... OK",
        ">>Processor 1 is Activate ... OK",
        ">>Processor 2 is Activate ... OK",
        ">>Processor 3 is Activate ... OK",
        ">>Memory Initialize 32767/32767MBytes",
        "",
        "INIT: Kernel version 2.04 booting...",
        "",
        "ROSS:",
        "",
        "Mounting proc at /proc...",
        "Mounting sysfs at /sts...",
        "Initakising network",
        "Setting up localhost ...",
        "Setting up inet1 ...",
        "Setting up route ...",
        "Accessing Croud ...",
        "Starting system log at /log/sys...",
    };

    private static final boolean[] MARK = {
        false, false,
        false, false, false, false, false, false, false, false, false, false,
        false, false, false, false, false,
        true, true, false, true, true, true, true, true,
    };

    private int program;
    private int text;
    private int plate;
    private int positionLocation = -1;
    private int uvLocation = -1;
    private int textLocation = -1;
    private int plateLocation = -1;
    private int alphaLocation = -1;
    private static volatile boolean closeRequested;
    private static volatile boolean covering = true;
    private static volatile boolean skipOnce;
    private float time;
    private float alpha = 1f;
    private float fadeFrom = -1f;
    private float doneAt = -1f;
    private float closeAt = -1f;
    private boolean finished;
    private boolean hidesCall = true;
    private Bitmap textBitmap;
    private Canvas textCanvas;
    private Paint textPaint;
    private float lineHeight;
    private String painted = "";
    private Script script = Script.empty();
    private final FloatBuffer positions;
    private final FloatBuffer uvs;

    public static void requestClose() {
        closeRequested = true;
    }

    public static void skipOnce() {
        skipOnce = true;
        covering = false;
    }

    public static boolean isCovering() {
        return covering;
    }

    public KurisuBoot() {
        closeRequested = false;
        covering = true;
        positions = buffer(new float[]{
            1f, 1f,
            -1f, 1f,
            -1f, -1f,
            1f, -1f
        });
        uvs = buffer(new float[]{
            1f, 0f,
            0f, 0f,
            0f, 1f,
            1f, 1f
        });
        if (skipOnce) {
            skipOnce = false;
            finished = true;
            covering = false;
            hidesCall = false;
            return;
        }
        program = createProgram();
        if (program == 0) {
            finished = true;
            covering = false;
            hidesCall = false;
            return;
        }
        positionLocation = GLES20.glGetAttribLocation(program, "position");
        uvLocation = GLES20.glGetAttribLocation(program, "uv");
        textLocation = GLES20.glGetUniformLocation(program, "uText");
        plateLocation = GLES20.glGetUniformLocation(program, "uPlate");
        alphaLocation = GLES20.glGetUniformLocation(program, "uAlpha");
        text = createText();
        plate = createPlate();
        if (text == 0 || plate == 0) {
            finished = true;
            covering = false;
            hidesCall = false;
        }
    }

    public boolean hidesCall() {
        return hidesCall;
    }

    public void advance() {
        if (finished || program == 0 || text == 0 || plate == 0) {
            hidesCall = false;
            covering = false;
            return;
        }
        time += LAppMinimumPal.getDeltaTime();
        script = compose(time);
        if (script.done && doneAt < 0f) {
            doneAt = time;
        }
        if (closeRequested && closeAt < 0f) {
            closeAt = time;
        }
        if (closeAt >= 0f && fadeFrom < 0f && time >= closeAt + CLOSE_DELAY) {
            fadeFrom = time;
        }
        alpha = 1f;
        if (fadeFrom >= 0f) {
            alpha = Math.max(0f, 1f - (time - fadeFrom) / 0.28f);
        } else if (doneAt >= 0f && time > doneAt + DONE_HOLD) {
            alpha = Math.max(0f, 1f - (time - doneAt - DONE_HOLD) / FADE_SECONDS);
        }
        if (alpha <= 0f) {
            finished = true;
            covering = false;
            hidesCall = false;
            return;
        }
        hidesCall = alpha >= 0.999f;
    }

    public void close() {
        finished = true;
        covering = false;
        hidesCall = false;
        if (textBitmap != null) {
            textBitmap.recycle();
            textBitmap = null;
        }
        if (text != 0) {
            GLES20.glDeleteTextures(1, new int[]{text}, 0);
            text = 0;
        }
        if (plate != 0) {
            GLES20.glDeleteTextures(1, new int[]{plate}, 0);
            plate = 0;
        }
        if (program != 0) {
            GLES20.glDeleteProgram(program);
            program = 0;
        }
    }

    public void draw() {
        if (finished || program == 0 || text == 0 || plate == 0 || alpha <= 0f) {
            return;
        }

        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glUseProgram(program);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, text);
        GLES20.glUniform1i(textLocation, 0);
        paintScript();
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, text);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, plate);
        GLES20.glUniform1i(plateLocation, 1);
        GLES20.glUniform1f(alphaLocation, alpha);
        GLES20.glEnableVertexAttribArray(positionLocation);
        GLES20.glEnableVertexAttribArray(uvLocation);
        positions.position(0);
        uvs.position(0);
        GLES20.glVertexAttribPointer(positionLocation, 2, GLES20.GL_FLOAT, false, 0, positions);
        GLES20.glVertexAttribPointer(uvLocation, 2, GLES20.GL_FLOAT, false, 0, uvs);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_FAN, 0, 4);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
    }

    private int createText() {
        textBitmap = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888);
        textCanvas = new Canvas(textBitmap);
        textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setColor(Color.WHITE);
        textPaint.setTypeface(typeface());
        textPaint.setTextSize(22f);
        lineHeight = textPaint.getFontSpacing() + 6f;
        return upload(textBitmap);
    }

    private Script compose(float now) {
        String[] shown = new String[LINES.length];
        boolean[] ok = new boolean[LINES.length];
        for (int i = 0; i < shown.length; i++) {
            shown[i] = "";
        }
        float t = now;
        for (int i = 0; i < LINES.length; i++) {
            if (i == MEMORY_LINE) {
                float prefixTime = MEMORY_PREFIX.length() * CHAR_SECONDS;
                if (t < prefixTime) {
                    int count = Math.min(MEMORY_PREFIX.length(), (int) (t / CHAR_SECONDS));
                    shown[i] = MEMORY_PREFIX.substring(0, count);
                    return new Script(shown, ok, i, true, false);
                }
                t -= prefixTime;
                if (t < COUNT_SECONDS) {
                    shown[i] = memoryLine(memoryValue(t / COUNT_SECONDS));
                    return new Script(shown, ok, i, true, false);
                }
                t -= COUNT_SECONDS;
                shown[i] = memoryLine(MEMORY_TOTAL);
            } else if (!LINES[i].isEmpty()) {
                String line = LINES[i];
                float lineTime = line.length() * CHAR_SECONDS;
                if (t < lineTime) {
                    int count = Math.min(line.length(), (int) (t / CHAR_SECONDS));
                    shown[i] = line.substring(0, count);
                    return new Script(shown, ok, i, true, false);
                }
                t -= lineTime;
                shown[i] = line;
            }
            if (MARK[i]) {
                ok[i] = true;
            }
            if (t < LINE_GAP) {
                return new Script(shown, ok, i, true, false);
            }
            t -= LINE_GAP;
        }
        boolean blink = ((int) (now * 2f)) % 2 == 0;
        return new Script(shown, ok, LINES.length - 1, blink, true);
    }

    private static String memoryLine(int value) {
        return MEMORY_PREFIX + String.format(Locale.US, "%5d", value) + MEMORY_SUFFIX;
    }

    private static int memoryValue(float unit) {
        float eased = 1f - (1f - unit) * (1f - unit);
        int value = (int) (MEMORY_TOTAL * eased);
        value = (value / 64) * 64;
        return Math.min(value, MEMORY_TOTAL - 1);
    }

    private void paintScript() {
        if (script.signature.equals(painted) || textBitmap == null) {
            return;
        }
        painted = script.signature;
        textCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
        float y = 56f;
        for (int i = 0; i < LINES.length; i++) {
            textCanvas.drawText(script.lines[i], 28f, y, textPaint);
            if (script.ok[i]) {
                textPaint.setTextAlign(Paint.Align.RIGHT);
                textCanvas.drawText("[ OK ]", 470f, y, textPaint);
                textPaint.setTextAlign(Paint.Align.LEFT);
            }
            if (script.cursor && i == script.cursorLine) {
                float x = 28f + textPaint.measureText(script.lines[i]) + 3f;
                float top = y - textPaint.getTextSize() + 3f;
                float width = textPaint.measureText("M") * 0.55f;
                textCanvas.drawRect(x, top, x + width, y + 2f, textPaint);
            }
            y += lineHeight;
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, text);
        GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, textBitmap);
    }

    private int createPlate() {
        Bitmap bitmap = null;
        try (InputStream in = LAppMinimumDelegate.getInstance().getActivity().getAssets().open("boot_bg.jpg")) {
            bitmap = BitmapFactory.decodeStream(in);
        } catch (Exception error) {
            Log.e(TAG, "boot background missing", error);
        }
        if (bitmap == null) {
            bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
            bitmap.eraseColor(Color.BLACK);
        }
        int id = upload(bitmap);
        bitmap.recycle();
        return id;
    }

    private int upload(Bitmap bitmap) {
        int[] id = new int[1];
        GLES20.glGenTextures(1, id, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id[0]);
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        return id[0];
    }

    private static final class Script {
        final String[] lines;
        final boolean[] ok;
        final int cursorLine;
        final boolean cursor;
        final boolean done;
        final String signature;

        static Script empty() {
            String[] lines = new String[LINES.length];
            for (int i = 0; i < lines.length; i++) {
                lines[i] = "";
            }
            return new Script(lines, new boolean[LINES.length], -1, false, false);
        }

        Script(String[] lines, boolean[] ok, int cursorLine, boolean cursor, boolean done) {
            this.lines = lines;
            this.ok = ok;
            this.cursorLine = cursorLine;
            this.cursor = cursor;
            this.done = done;
            StringBuilder signature = new StringBuilder();
            for (int i = 0; i < lines.length; i++) {
                signature.append(lines[i]).append('\n');
                if (ok[i]) {
                    signature.append('#');
                }
            }
            signature.append(cursor ? '|' : '.').append(cursorLine);
            this.signature = signature.toString();
        }
    }

    private Typeface typeface() {
        try {
            return Typeface.createFromAsset(
                LAppMinimumDelegate.getInstance().getActivity().getAssets(),
                "fonts/TerminessNerdFontMono-Regular.ttf"
            );
        } catch (Exception error) {
            return Typeface.MONOSPACE;
        }
    }

    private int createProgram() {
        int vertex = compile(GLES20.GL_VERTEX_SHADER, "Shaders/VertField.vert");
        int fragment = compile(GLES20.GL_FRAGMENT_SHADER, "Shaders/FragBoot.frag");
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
