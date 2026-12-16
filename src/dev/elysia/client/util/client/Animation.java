package dev.elysia.client.util.client;

/**
 * 指数平滑动画。每帧调用一次 {@link #update()} 即可，时间基于 nanoTime，
 * 和帧率无关。
 */
public final class Animation {

    private final float speed;

    private float value;
    private float target;
    private long lastUpdate = System.nanoTime();

    public Animation(float initial) {
        this(initial, 16f);
    }

    /**
     * @param initial 初始值
     * @param speed   收敛速度，越大越快（10 ≈ 0.1s，25 ≈ 0.04s）
     */
    public Animation(float initial, float speed) {
        this.value = initial;
        this.target = initial;
        this.speed = speed;
    }

    public void update() {
        long now = System.nanoTime();
        float dt = (now - lastUpdate) / 1_000_000_000f;
        lastUpdate = now;

        if (dt <= 0f) return;
        if (dt > 0.1f) dt = 0.1f;   // 卡顿 / 切窗口后不要瞬移

        value += (target - value) * (1f - (float) Math.exp(-speed * dt));

        if (Math.abs(target - value) < 0.0005f) value = target;
    }

    public float get() {
        return value;
    }

    public float getTarget() {
        return target;
    }

    public void setTarget(float target) {
        this.target = target;
    }

    public void set(float value) {
        this.value = value;
        this.target = value;
        this.lastUpdate = System.nanoTime();
    }

    public boolean isDone() {
        return Math.abs(target - value) < 0.0005f;
    }

    /** 0~1 的 easeOutCubic，常用于滑入 / 缩放。 */
    public static float easeOutCubic(float t) {
        t = clamp01(t);
        float u = 1f - t;
        return 1f - u * u * u;
    }

    /** 0~1 的 easeOutQuint，更快的收尾。 */
    public static float easeOutQuint(float t) {
        t = clamp01(t);
        float u = 1f - t;
        return 1f - u * u * u * u * u;
    }

    public static float clamp01(float t) {
        return t < 0f ? 0f : (t > 1f ? 1f : t);
    }

    public static float lerp(float a, float b, float t) {
        return a + (b - a) * clamp01(t);
    }

    public static int lerpColor(int c1, int c2, float t) {
        t = clamp01(t);
        int a1 = c1 >>> 24 & 0xFF, r1 = c1 >> 16 & 0xFF, g1 = c1 >> 8 & 0xFF, b1 = c1 & 0xFF;
        int a2 = c2 >>> 24 & 0xFF, r2 = c2 >> 16 & 0xFF, g2 = c2 >> 8 & 0xFF, b2 = c2 & 0xFF;

        int a = (int) (a1 + (a2 - a1) * t);
        int r = (int) (r1 + (r2 - r1) * t);
        int g = (int) (g1 + (g2 - g1) * t);
        int b = (int) (b1 + (b2 - b1) * t);
        return a << 24 | r << 16 | g << 8 | b;
    }
}
