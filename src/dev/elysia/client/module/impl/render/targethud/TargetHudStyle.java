package dev.elysia.client.module.impl.render.targethud;

import dev.elysia.client.util.client.SmoothFloat;
import net.minecraft.client.entity.AbstractClientPlayer;

/**
 * TargetHUD 样式基类（移植自 Hazel-NextGen / Southside 的 9 个 TargetHud* 类的共同部分）。
 *
 * <p>坐标语义与 Southside 一致：{@code draw(x, y, main)} 的 (x, y) 是
 * 当前目标行的左上角，样式内部自行叠加 {@link #offsetAnimation} 的滑动偏移。
 */
public abstract class TargetHudStyle {

    public final SmoothFloat offsetAnimation = new SmoothFloat(0f, 3f);
    public final SmoothFloat healthAnimation = new SmoothFloat(1f, 3f);

    public AbstractClientPlayer player;

    /** @param main 该玩家是否是 KillAura 的当前主目标。 */
    public abstract void draw(float x, float y, boolean main);

    protected float healthPct() {
        if (player == null || player.getMaxHealth() <= 0f) return 0f;
        float pct = player.getHealth() / player.getMaxHealth();
        return pct < 0f ? 0f : Math.min(pct, 1f);
    }

    protected void updateHealth() {
        healthAnimation.update(healthPct());
    }

    protected static float clamp01(float v) {
        return v < 0f ? 0f : Math.min(v, 1f);
    }
}
