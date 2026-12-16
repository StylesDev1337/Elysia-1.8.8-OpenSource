package dev.elysia.client.util.client;

import org.apache.commons.lang3.RandomUtils;

public class TimerUtil {
    public long lastMS = System.currentTimeMillis();

    public final long getDifference() {
        return this.getCurrentMS() - this.lastMS;
    }

    public long getCurrentMS() {
        // 必须与 reset()/构造器同用 System.currentTimeMillis()。
        // 旧实现这里是 System.nanoTime()/1e6（几百万量级），而 lastMS 是
        // currentTimeMillis（约 1.7 万亿）——相减得到巨大负数，hasReached() 永远返回 false，
        // 导致 ThrowableAura 不扔、MLG 状态机卡在 WAIT_LANDING 再也不放水。
        return System.currentTimeMillis();
    }

    public void reset() {
        this.lastMS = System.currentTimeMillis();
    }

    public boolean hasReached(double milliseconds) {
        return (double) (this.getCurrentMS() - this.lastMS) >= milliseconds;
    }

    public static long randomDelay(int minDelay, int maxDelay) {
        return RandomUtils.nextInt(minDelay, maxDelay);
    }

    public boolean hasTimeElapsed(long time, boolean reset) {
        if (System.currentTimeMillis() - this.lastMS > time) {
            if (reset) {
                this.reset();
            }
            return true;
        }
        return false;
    }

    public boolean hasTimeElapsed(long time) {
        return System.currentTimeMillis() - this.lastMS > time;
    }

    public boolean delay(float time) {
        return (float) (System.currentTimeMillis() - this.lastMS) >= time;
    }

    public boolean hasTimeElapsed(double time) {
        return this.hasTimeElapsed((long) time);
    }

    public long getTime() {
        return System.currentTimeMillis() - this.lastMS;
    }

    public void setTime(long time) {
        this.lastMS = time;
    }
}
