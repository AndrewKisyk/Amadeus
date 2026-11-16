package com.example.yink.amadeus;

/**
 * Face state read by the Live2D renderer on the GL thread.
 */
public final class KurisuExpression {
    public static volatile int mood = R.drawable.kurisu_normal;
    /** Visualizer loudness, same scale as the old sprite switch. */
    public static volatile float mouthOpen = 0f;
    public static volatile boolean speaking = false;

    private KurisuExpression() {
    }
}
