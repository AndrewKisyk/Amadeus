package com.example.yink.amadeus;

/**
 * Cutscene face. 0–2s is a resting face. 2–6s is a shouted smile and the
 * body hops while she is speaking. From 6s the face holds the editor pose,
 * the mouth keeps talking, and the same hop continues. Hair is left to the model's physics.
 */
public final class KurisuCutscene {
    public static volatile boolean active;
    public static volatile float time;

    public static volatile float eyeOpen = 1f;
    public static volatile float eyeSmile;
    public static volatile float browLY;
    public static volatile float browRY;
    public static volatile float browLX;
    public static volatile float browRX;
    public static volatile float browLAngle;
    public static volatile float browRAngle;
    public static volatile float browLForm;
    public static volatile float browRForm;
    public static volatile float mouthForm;
    public static volatile float cheek;
    public static volatile float angleX;
    public static volatile float angleY;
    public static volatile float angleZ;
    public static volatile float bodyX;
    public static volatile float bodyY;
    public static volatile float bodyZ;
    public static volatile float breath = 0.5f;

    private KurisuCutscene() {
    }

    public static void start() {
        active = true;
        time = 0f;
        sample(0f);
    }

    public static void clear() {
        if (!active) {
            return;
        }
        active = false;
        KurisuExpression.mood = R.drawable.kurisu_normal;
    }

    public static void pose(float seconds) {
        time = Math.max(0f, seconds);
        active = true;
    }

    public static void sample(float voice) {
        if (time < 2f) {
            rest();
        } else {
            shout(voice);
        }
        if (time >= 6f) {
            float blend = Math.min(1f, (time - 6f) / 0.28f);
            eyeOpen = mix(eyeOpen, 0f, blend);
            eyeSmile = mix(eyeSmile, 1f, blend);
            browLY = mix(browLY, -1f, blend);
            browRY = mix(browRY, -1f, blend);
            browLX = mix(browLX, 0.1f, blend);
            browRX = mix(browRX, -0.6f, blend);
            browLAngle = mix(browLAngle, 0f, blend);
            browRAngle = mix(browRAngle, 0f, blend);
            browLForm = mix(browLForm, 0.3f, blend);
            browRForm = mix(browRForm, 0f, blend);
            mouthForm = mix(mouthForm, 0.8f, blend);
            cheek = mix(cheek, 0f, blend);
            float hop = Math.max(0f, Math.min(1f, voice));
            angleX = mix(0f, -13.3f, blend);
            angleY = mix(hop * 12f, 30f - hop * 10f, blend);
            angleZ = mix(0f, 28f, blend);
            bodyX = 0f;
            bodyY = hop * 8f;
            bodyZ = 0f;
            breath = 0.2f + hop * 0.55f;
        }
    }

    private static void rest() {
        eyeOpen = 1f;
        eyeSmile = 0f;
        browLY = 0f;
        browRY = 0f;
        browLX = 0f;
        browRX = 0f;
        browLAngle = 0f;
        browRAngle = 0f;
        browLForm = 0f;
        browRForm = 0f;
        mouthForm = 0.05f;
        cheek = 0f;
        angleX = 0f;
        angleY = 0f;
        angleZ = 0f;
        bodyX = 0f;
        bodyY = 0f;
        bodyZ = 0f;
        breath = 0.5f + 0.5f * (float) Math.sin(time * 1.4);
    }

    private static void shout(float voice) {
        float hop = Math.max(0f, Math.min(1f, voice));
        eyeOpen = 1f;
        eyeSmile = 0.2f;
        browLY = 0.35f;
        browRY = 0.35f;
        browLX = 0f;
        browRX = 0f;
        browLAngle = 0f;
        browRAngle = 0f;
        browLForm = 0.15f;
        browRForm = 0.15f;
        mouthForm = 0.8f;
        cheek = 0.2f;
        angleX = 0f;
        angleY = hop * 12f;
        angleZ = 0f;
        bodyX = 0f;
        bodyY = hop * 8f;
        bodyZ = 0f;
        breath = 0.2f + hop * 0.55f;
    }

    private static float mix(float from, float to, float blend) {
        return from + (to - from) * blend;
    }
}
