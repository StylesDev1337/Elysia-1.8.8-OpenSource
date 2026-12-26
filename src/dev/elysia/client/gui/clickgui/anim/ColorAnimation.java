package dev.elysia.client.gui.clickgui.anim;

/**
 * ARGB 颜色插值动画，对应 Aluminium 的 ColorAnimation。
 */
public class ColorAnimation {

    private int startColor;
    private int endColor;
    private int current;
    private long startTime;
    private int duration;

    public ColorAnimation(int startColor, int endColor, int duration) {
        this.startColor = startColor;
        this.endColor = startColor;
        this.current = startColor;
        this.duration = Math.max(1, duration);
        this.startTime = System.currentTimeMillis();
    }

    public void change(int newColor) {
        if (endColor == newColor) return;
        this.startColor = getOutput();
        this.endColor = newColor;
        this.startTime = System.currentTimeMillis();
    }

    public int getOutput() {
        long elapsed = System.currentTimeMillis() - startTime;
        double t = elapsed / (double) duration;
        if (t >= 1.0) {
            current = endColor;
            return current;
        }
        if (t < 0) t = 0;
        double ease = 1.0 - (1.0 - t) * (1.0 - t);
        int a = lerp((startColor >>> 24) & 0xFF, (endColor >>> 24) & 0xFF, ease);
        int r = lerp((startColor >> 16) & 0xFF, (endColor >> 16) & 0xFF, ease);
        int g = lerp((startColor >> 8) & 0xFF, (endColor >> 8) & 0xFF, ease);
        int b = lerp(startColor & 0xFF, endColor & 0xFF, ease);
        current = (a << 24) | (r << 16) | (g << 8) | b;
        return current;
    }

    private static int lerp(int a, int b, double t) {
        return (int) Math.round(a + (b - a) * t);
    }

    public int getEndColor() {
        return endColor;
    }
}
