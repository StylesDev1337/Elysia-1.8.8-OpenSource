package cc.polyfrost.oneconfig.internal.utils;

import cc.polyfrost.oneconfig.gui.animations.*;
import cc.polyfrost.oneconfig.internal.assets.Colors;
import cc.polyfrost.oneconfig.libs.universal.UResolution;
import cc.polyfrost.oneconfig.renderer.NanoVGHelper;
import cc.polyfrost.oneconfig.renderer.asset.Icon;
import cc.polyfrost.oneconfig.renderer.font.Fonts;
import cc.polyfrost.oneconfig.renderer.scissor.Scissor;
import cc.polyfrost.oneconfig.renderer.scissor.ScissorHelper;
import cc.polyfrost.oneconfig.utils.InputHandler;
import cc.polyfrost.oneconfig.utils.MathUtils;
import cc.polyfrost.oneconfig.utils.Notifications;
import cc.polyfrost.oneconfig.utils.color.ColorPalette;
import cc.polyfrost.oneconfig.utils.color.ColorUtils;
import dev.elysia.client.nvg.render.BlurRenderer;
import dev.elysia.client.nvg.render.RenderUtil;
import dev.elysia.client.util.client.SmoothFloat;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.Callable;

public final class Notification {

    public enum Type { INFO, SUCCESS, WARNING, ERROR }

    private final String title;
    private final String message;
    private final Icon icon;
    private final Type type;
    private final Animation animation;
    private final Callable<Float> progressBar;
    private final Runnable action;
    private final InputHandler inputHandler = new InputHandler();
    private final ColorAnimation bgColor = new ColorAnimation(
            new ColorPalette(Colors.GRAY_800, Colors.GRAY_700, Colors.GRAY_900));
    private final ColorAnimation titleColor = new ColorAnimation(
            new ColorPalette(Colors.WHITE_80, Colors.WHITE, Colors.WHITE));
    private final ColorAnimation messageColor = new ColorAnimation(
            new ColorPalette(Colors.WHITE_60, Colors.WHITE_90, Colors.WHITE_90));
    private boolean hovered = false;

    // ---- 时间 ----
    private final long createdAt = System.currentTimeMillis();
    private final float durationMs;

    // ---- Naven 动画 ----
    private final SmoothFloat navenEnter = new SmoothFloat(0f, 12f);
    private final SmoothFloat navenExit = new SmoothFloat(0f, 10f);
    private boolean navenLeaving = false;

    // ============================================================
    //  构造器
    // ============================================================

    public Notification(String title, String message, @Nullable Icon icon, float duration,
                        @Nullable Callable<Float> progressBar, @Nullable Runnable action) {
        this(title, message, icon, Type.INFO, duration, progressBar, action);
    }

    public Notification(String title, String message, @Nullable Icon icon, Type type, float duration,
                        @Nullable Callable<Float> progressBar, @Nullable Runnable action) {
        this.title = title;
        this.message = message;
        this.icon = icon;
        this.type = type == null ? Type.INFO : type;
        this.durationMs = duration;
        this.animation = new ChainedAnimation(
                new EaseInOutQuad(250, 0, 330, false),
                progressBar == null
                        ? new DummyAnimation(330, duration)
                        : new DummyAnimation(330, () -> progressBar.call() >= 1f),
                new EaseInOutQuad(250, 330, 0, false)
        );
        this.progressBar = progressBar;
        this.action = action;
    }

    // ============================================================
    //  绘制分流
    // ============================================================

    public float draw(final long vg, float y, float scale, float deltaTime) {
//        if (Notifications.INSTANCE.style == NotificationStyle.NAVEN) {
//            return drawNaven(vg, y, scale, deltaTime);
//        }
        return drawDefault(vg, y, scale, deltaTime);
    }

    private float drawDefault(final long vg, float y, float scale, float deltaTime) {
        NanoVGHelper renderer = NanoVGHelper.INSTANCE;

        renderer.scale(vg, scale, scale);
        inputHandler.scale(scale, scale);

        float x = (UResolution.getWindowWidth() / scale - animation.get(hovered ? 0 : deltaTime));
        float textX = icon == null ? x + 16 : x + 64;
        float textMaxLength = icon == null ? 268 : 220;
        float messageHeight = renderer.getWrappedStringHeight(vg, message, textMaxLength, 12f, 1f, Fonts.REGULAR);
        float height = getHeight(messageHeight);
        y -= height;
        hovered = inputHandler.isAreaHovered(x, y, 314, height);
        if (hovered && inputHandler.isClicked() && action != null) action.run();
        boolean pressed = hovered && inputHandler.isMouseDown();

        int customBackground = Notifications.INSTANCE.backgroundColor;
        int customText = Notifications.INSTANCE.textColor;
        int customProgress = Notifications.INSTANCE.progressBarColor;
        int bgColor = customBackground != 0
                ? ColorUtils.shade(customBackground, pressed ? 0.85f : (hovered ? 1.15f : 1f))
                : this.bgColor.getColor(hovered, pressed);
        int titleColor = customText != 0 ? customText : this.titleColor.getColor(hovered, pressed);
        int messageColor = customText != 0 ? customText : this.messageColor.getColor(hovered, pressed);
        int progressColor = customProgress != 0 ? customProgress : Colors.WHITE;
        int trackColor = customProgress != 0 ? ColorUtils.shade(customProgress, 0.5f) : Colors.WHITE_50;

        // ★ 50% alpha 背景（blur 已由 Notifications 在 setupAndDraw 前预糊）
        int bg50 = ColorUtils.setAlpha(bgColor, 128);
        renderer.drawRoundedRect(vg, x, y, 314f, height, bg50, 8f);

        if (icon != null)
            icon.draw(vg, x + 16f, y + (height - (progressBar == null ? 0f : 5f)) / 2f - 16f,
                    32f, 32f, titleColor, scale);
        renderer.drawText(vg, title, textX, y + 30, titleColor, 16f, Fonts.SEMIBOLD);
        renderer.drawWrappedString(vg, message, textX, y + 46, textMaxLength, messageColor, 12f, 1f, Fonts.REGULAR);

        if (progressBar != null) {
            try {
                ScissorHelper scissorHelper = ScissorHelper.INSTANCE;
                float progress = MathUtils.clamp(progressBar.call());
                Scissor scissor1 = scissorHelper.scissor(vg, x + 314f * progress, y + height - 5f,
                        314f * (1 - progress), 5f);
                renderer.drawRoundedRect(vg, x, y, 314f, height, trackColor, 8f);
                scissorHelper.resetScissor(vg, scissor1);
                Scissor scissor2 = scissorHelper.scissor(vg, x, y + height - 5f,
                        314f * progress - (314f * progress < 2.5f || 311.5f * progress > 2.5f ? 0f : 2.5f), 5f);
                renderer.drawRoundedRect(vg, x, y, 314f, height, progressColor, 8f);
                scissorHelper.resetScissor(vg, scissor2);
                if (314f * progress >= 2.5f && 311.5f * progress <= 2.5f)
                    renderer.drawRoundedRect(vg, x + 2.5f, y + height - 5f,
                            Math.max(0, 314f * progress - 5f), 5f, progressColor, 2.5f);
            } catch (Exception ignored) {}
        }
        renderer.resetTransform(vg);
        return height;
    }

    /**
     * 供 Notifications 在 setupAndDraw 之前预糊用：返回 {x, y, w, h}（逻辑坐标，未乘 scale）。
     * messageHeight 用估算（没有 vg 句柄调 getWrappedStringHeight），和 drawDefault 里真实 height 可能有几像素差，
     * 但 blur 是背景层，稍微大一点/小一点不影响观感。
     */
    public float[] getBlurBounds(float y, float scale, float deltaTime) {
        float x = (UResolution.getWindowWidth() / scale - animation.get(hovered ? 0 : deltaTime));
        float textMaxLength = icon == null ? 268 : 220;
        // 估算 message 换行高度：字符数 / 每行容量 * 12
        int perLine = Math.max(1, (int) (textMaxLength / 6f));
        int lines = Math.max(1, (message.length() + perLine - 1) / perLine);
        float messageHeight = lines * 12f;
        float height = getHeight(messageHeight);
        return new float[]{x, y - height, 314f, height};
    }

    // ============================================================
    //  Naven 样式
    // ============================================================

    private float drawNaven(final long vg, float y, float scale, float deltaTime) {
        NanoVGHelper renderer = NanoVGHelper.INSTANCE;

        renderer.scale(vg, scale, scale);
        inputHandler.scale(scale, scale);

        // ---- 推进动画 ----
        if (!navenLeaving) {
            navenEnter.update(1f);
        } else {
            navenExit.update(1f);
        }
        float enter = navenEnter.get();
        float exit = navenExit.get();
        float alpha = 1f - exit;

        // ---- 尺寸 ----
        float fontSize = 12f * scale;
        float padX = 12f * scale;
        float padY = 7f * scale;
        float radius = 6f * scale;
        float barHeight = 2f * scale;
        float barGap = 4f * scale;
        float enterOffset = 40f * scale;

        String text = (message == null || message.isEmpty())
                ? title
                : title + "   " + message;

        float textWidth = renderer.getTextWidth(vg, text, fontSize, Fonts.REGULAR);
        float textHeight = renderer.getTextHeight(vg, fontSize, Fonts.REGULAR);
        float width = textWidth + padX * 2f;
        float height = textHeight + padY * 2f
                + (progressBar != null ? barGap + barHeight : 0f);

        // ---- 位置 ----
        float x = (UResolution.getWindowWidth() / scale - width) / 2f;
        float yEntered = y - height;
        float yFinal = yEntered + (1f - enter) * enterOffset + exit * 20f;

        // ---- 交互 ----
        hovered = inputHandler.isAreaHovered(x, yFinal, width, height);
        if (hovered && inputHandler.isClicked() && action != null) action.run();
        boolean pressed = hovered && inputHandler.isMouseDown();

        // ---- 颜色 ----
        int bg = applyAlpha(navenBackgroundColor(type), alpha);
        int textColor = applyAlpha(cc.polyfrost.oneconfig.internal.assets.Colors.WHITE, alpha);
        int trackColor = applyAlpha(darken(navenBackgroundColor(type), 0.55f), alpha);

        // ---- 画背景 ----
        renderer.drawRoundedRect(vg, x, yFinal, width, height, bg, radius);

        // ---- 画文字 ----
        renderer.drawText(vg, text, x + padX, yFinal + padY + textHeight / 2f,
                textColor, fontSize, Fonts.REGULAR);

        // ---- 画进度条 ----
        if (progressBar != null) {
            try {
                float progress = MathUtils.clamp(progressBar.call());
                float barY = yFinal + height - barHeight - padY * 0.5f;
                float barX = x + padX;
                float trackW = width - padX * 2f;

                renderer.drawRoundedRect(vg, barX, barY, trackW, barHeight,
                        trackColor, barHeight / 2f);

                if (progress > 0f) {
                    renderer.drawRoundedRect(vg, barX, barY, trackW * progress, barHeight,
                            applyAlpha(cc.polyfrost.oneconfig.internal.assets.Colors.WHITE, alpha), barHeight / 2f);
                }
            } catch (Exception ignored) {}
        }

        renderer.resetTransform(vg);
        return height;
    }

    // ============================================================
    //  生命周期
    // ============================================================

    /** Naven 模式下触发退场。 */
    public void startLeaving() {
        this.navenLeaving = true;
    }

    public boolean isLeaving() {
        return navenLeaving;
    }

    /** Naven 模式：退场是否完成。 */
    public boolean isNavenFinished() {
        return navenLeaving && navenExit.get() >= 0.99f;
    }

    /** duration 是否到期（duration <= 0 表示无限）。 */
    public boolean isDurationExpired() {
        return durationMs > 0 && System.currentTimeMillis() - createdAt >= (long) durationMs;
    }

    @Nullable
    public Callable<Float> getProgressBar() {
        return progressBar;
    }

    public boolean isFinished() {
        if (Notifications.INSTANCE.style == NotificationStyle.NAVEN) {
            return isNavenFinished();
        }
        return animation.isFinished();
    }

    // ============================================================
    //  工具
    // ============================================================

    private float getHeight(float messageHeight) {
        float height = 68 + messageHeight;
        if (progressBar != null) height += 5f;
        return height;
    }

    private static int navenBackgroundColor(Type type) {
        switch (type) {
            case SUCCESS: return 0xFF22C55E;
            case ERROR:   return 0xFFEF4444;
            case WARNING: return 0xFFF59E0B;
            case INFO:
            default:      return 0xFF3B82F6;
        }
    }

    private static int applyAlpha(int argb, float alpha) {
        int a = (int) (((argb >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, alpha)));
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    private static int darken(int argb, float factor) {
        int a = (argb >>> 24) & 0xFF;
        int r = (int) (((argb >> 16) & 0xFF) * factor);
        int g = (int) (((argb >> 8) & 0xFF) * factor);
        int b = (int) ((argb & 0xFF) * factor);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}