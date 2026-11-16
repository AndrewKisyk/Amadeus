package com.example.yink.amadeus;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

/**
 * Tilt offset for the lock-screen style parallax.
 * Uses the fused game rotation vector, then the same rotation-matrix
 * terms as the article, so the shift does not jump near 90 degrees.
 * x and y stay in about -1..1. The pose when listening starts is zero.
 */
public final class KurisuParallax implements SensorEventListener {
    public static volatile float x;
    public static volatile float y;

    private final float[] initial = new float[9];
    private final float[] current = new float[9];
    private boolean hasInitial;
    private SensorManager sensors;

    public void start(Context context) {
        if (sensors != null) {
            return;
        }
        sensors = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
        Sensor sensor = sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
        if (sensor == null) {
            sensor = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        }
        if (sensor == null) {
            return;
        }
        hasInitial = false;
        x = 0f;
        y = 0f;
        sensors.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME);
    }

    public void stop() {
        if (sensors != null) {
            sensors.unregisterListener(this);
        }
        sensors = null;
        hasInitial = false;
        x = 0f;
        y = 0f;
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (!hasInitial) {
            SensorManager.getRotationMatrixFromVector(initial, event.values);
            hasInitial = true;
            return;
        }
        SensorManager.getRotationMatrixFromVector(current, event.values);
        float rawX = -(initial[2] * current[0]
            + initial[5] * current[3]
            + initial[8] * current[6]);
        float rawY = -(initial[2] * current[1]
            + initial[5] * current[4]
            + initial[8] * current[7]);
        x = clamp(rawX);
        y = clamp(rawY);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    private static float clamp(float value) {
        if (value < -1f) {
            return -1f;
        }
        if (value > 1f) {
            return 1f;
        }
        return value;
    }
}
