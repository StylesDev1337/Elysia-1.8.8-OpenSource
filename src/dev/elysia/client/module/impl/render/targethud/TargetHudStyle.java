package dev.elysia.client.module.impl.render.targethud;

import dev.elysia.client.module.impl.render.TargetHud;
import dev.elysia.client.nvg.NanoVGQueue;
import dev.elysia.client.nvg.render.BlurRenderer;
import dev.elysia.client.nvg.render.RenderUtil;
import dev.elysia.client.util.client.SmoothFloat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;

/**
 * TargetHUD 样式基类（移植自 Hazel-NextGen / Southside 的 9 个 TargetHud* 类的共同部分）。
 *
 * <p>坐标语义与 Southside 一致：{@code draw(x, y, main)} 的 (x, y) 是
 * 当前目标行的左上角，样式内部自行叠加 {@link #offsetAnimation} 的滑动偏移。
 *
 * <p>Blur 背景：NanoVG 缩放变换不作用于 GL 队列，所以 blur 需要手动把
 * 本地坐标变换到屏幕坐标；色层仍走 NVG（自动被 HUD Scale 缩放）。
 */
public abstract class TargetHudStyle {

    protected static final Minecraft mc = Minecraft.getMinecraft();

    public final SmoothFloat offsetAnimation = new SmoothFloat(0f, 20f);
    public final SmoothFloat healthAnimation = new SmoothFloat(1f, 5f);
    public AbstractClientPlayer player;

    /** HUD 原点与缩放，由 TargetHudElement 在 draw 前写入，供 blur 坐标变换。 */
    public float originX, originY;
    public float hudScale = 1f;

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

    // ============================================================
    //  Blur 背景
    // ============================================================

    /**
     * 圆角毛玻璃背景：blur 走 GL 队列（需屏幕坐标），半透明色层走 NVG
     * （本地坐标，由 HUD Scale 变换自动缩放）。blur 不可用时回退为提高
     * 不透明度的纯色底。
     *
     * @param lx,ly    本地坐标（未乘 HUD Scale）
     * @param radius   本地圆角
     * @param overlay  blur 上的半透明叠色（回退时 alpha 会自动提高）
     */
    protected void blurBackground(float lx, float ly, float w, float h,
                                  float radius, int overlay) {
        boolean useBlur = BlurRenderer.isAvailable()
                && TargetHud.INSTANCE != null
                && TargetHud.INSTANCE.blur.getValue();
        if (useBlur) {
            float sx = originX + (lx - originX) * hudScale;
            float sy = originY + (ly - originY) * hudScale;
            float sw = w * hudScale;
            float sh = h * hudScale;
            float sr = radius * hudScale;
            NanoVGQueue.gl(() -> BlurRenderer.render(sx, sy, sw, sh, sr));
            RenderUtil.drawRoundedRect(lx, ly, w, h, radius, overlay);
        } else {
            int a = Math.min(255, ((overlay >>> 24) & 0xFF) + 130);
            int fallback = (a << 24) | (overlay & 0xFFFFFF);
            RenderUtil.drawRoundedRect(lx, ly, w, h, radius, fallback);
        }
    }

    /** 直角版 blur 背景（Myau 等无圆角样式用）。 */
    protected void blurBackgroundRect(float lx, float ly, float w, float h, int overlay) {
        boolean useBlur = BlurRenderer.isAvailable()
                && TargetHud.INSTANCE != null
                && TargetHud.INSTANCE.blur.getValue();
        if (useBlur) {
            float sx = originX + (lx - originX) * hudScale;
            float sy = originY + (ly - originY) * hudScale;
            float sw = w * hudScale;
            float sh = h * hudScale;
            NanoVGQueue.gl(() -> BlurRenderer.render(sx, sy, sw, sh, 0f));
            RenderUtil.drawRect(lx, ly, w, h, overlay);
        } else {
            int a = Math.min(255, ((overlay >>> 24) & 0xFF) + 130);
            int fallback = (a << 24) | (overlay & 0xFFFFFF);
            RenderUtil.drawRect(lx, ly, w, h, fallback);
        }
    }
}
