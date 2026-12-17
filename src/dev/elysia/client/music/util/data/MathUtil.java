package dev.elysia.client.music.util.data;

public class MathUtil {
    public static Float interpolate(float oldValue, float newValue, float interpolationValue) {
        return oldValue + (newValue - oldValue) * interpolationValue;
    }

    public static float interpolateFloat(float oldValue, float newValue, double interpolationValue) {
        return interpolate(oldValue, newValue, (float) interpolationValue);
    }

    public static int interpolateInt(int oldValue, int newValue, double interpolationValue) {
        return Math.round(interpolate(oldValue, newValue, (float) interpolationValue));
    }
}
