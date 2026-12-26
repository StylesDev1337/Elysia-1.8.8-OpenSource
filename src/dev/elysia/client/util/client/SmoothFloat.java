package dev.elysia.client.util.client;

/**
 * Tiny exponential-smoothing value（移植自 Hazel-NextGen），TargetHUD 等
 * HUD 动画用：每帧调用 {@link #update(float)} 给目标值，{@link #get()} 取平滑值。
 */
public final class SmoothFloat {

    private final float speed;
    private float value;
    private float target;
    private long last = 0L;

    public SmoothFloat(float initial, float speed) {
        this.value = initial;
        this.target = initial;
        this.speed = speed;
    }

    /** Advances one frame towards the given target. */
    public void update(float target) {
        this.target = target;
        long now = System.nanoTime();
        float dt = last == 0L ? 0f : Math.min((now - last) / 1_000_000_000f, 0.1f);
        last = now;
        value += (target - value) * (1f - (float) Math.exp(-speed * dt));
    }

    /** The current smoothed value. */
    public float get() {
        return value;
    }

    /** The value the animation is moving towards. */
    public float target() {
        return target;
    }

    /** Jumps to the given value immediately. */
    public void set(float value) {
        this.value = value;
    }

    /**
     * 复位并清空时钟：立即跳到 value，下一次 {@link #update(float)} 的 dt 从 0 开始。
     * 模块关闭期间不再有帧回调，last 会停留在很久以前；若只 set 不重置时钟，
     * 重新开启的首帧 dt 会被 clamp 到 0.1s，动画几乎一帧直接跳完。
     */
    public void reset(float value) {
        this.value = value;
        this.target = value;
        this.last = 0L;
    }
}
