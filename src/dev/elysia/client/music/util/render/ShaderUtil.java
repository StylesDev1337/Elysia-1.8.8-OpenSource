package dev.elysia.client.music.util.render;

import dev.elysia.client.music.nanovg.NanoUtil;

import java.awt.Color;

/**
 * Aluminium 的 shader 圆角绘制（GL 着色器）在 Elysia 上用 NanoVG + Elysia 模糊管线实现。
 * 参数顺序沿用 Aluminium：varying 圆角为 (TL, TR, BL, BR)。
 */
public class ShaderUtil {

    public static void drawRound(float x, float y, float width, float height, float radius, Color color) {
        NanoUtil.drawRoundedRect(x, y, width, height, radius, color);
    }

    public static void drawCircle(float centerX, float centerY, float radius, Color color) {
        NanoUtil.drawCircle(centerX, centerY, radius, color);
    }

    public static void drawVaryingRound(float x, float y, float width, float height,
                                        float radiusTL, float radiusTR, float radiusBL, float radiusBR, Color color) {
        // NanoVG 参数顺序：leftTop, rightTop, rightBottom, leftBottom
        NanoUtil.drawRoundedRect(x, y, width, height, radiusTL, radiusTR, radiusBR, radiusBL, color);
    }

    public static void drawGradientHorizontal(float x, float y, float width, float height, float radius, Color left, Color right) {
        drawGradientRound(x, y, width, height, radius, left, left, right, right);
    }

    public static void drawGradientVertical(float x, float y, float width, float height, float radius, Color top, Color bottom) {
        NanoUtil.drawGradientRoundedRectV(x, y, width, height, radius, top, bottom);
    }

    public static void drawGradientCornerLR(float x, float y, float width, float height, float radius, Color topLeft, Color bottomRight) {
        NanoUtil.drawGradientRoundedRectCornerLR(x, y, width, height, radius, topLeft, bottomRight);
    }

    /** 四色圆角渐变：与 Aluminium 一致的 (bottomLeft, topLeft, bottomRight, topRight) 参数。 */
    public static void drawGradientRound(float x, float y, float width, float height, float radius,
                                         Color bottomLeft, Color topLeft, Color bottomRight, Color topRight) {
        Color top = ColorUtil.interpolateColorC(topLeft, topRight, 0.5f);
        Color bottom = ColorUtil.interpolateColorC(bottomLeft, bottomRight, 0.5f);
        NanoUtil.drawGradientRoundedRectV(x, y, width, height, radius, top, bottom);
    }

    /** 绘制最近一次 RenderUtil.bindTexture(BufferedImage) 绑定的图片（圆角裁剪 + alpha）。 */
    public static void drawRoundTextured(float x, float y, float width, float height, float radius, float alpha) {
        NanoUtil.drawRoundImage(RenderUtil.getBoundImage(), x, y, width, height, radius, alpha);
    }

    /** 毛玻璃圆角面板（Elysia BlurRenderer + NanoVG 填充）。 */
    public static void drawBlurRound(float x, float y, float width, float height, float radius, Color color) {
        dev.elysia.client.nvg.render.RenderUtil.drawRoundedRectWithBlur(x, y, width, height, radius, color.getRGB());
    }

    /** 毛玻璃变角圆角面板（BlurRenderer 只取四角最小半径，由 Elysia RenderUtil 处理）。 */
    public static void drawBlurVaryingRound(float x, float y, float width, float height,
                                            float radiusTL, float radiusTR, float radiusBL, float radiusBR, Color color) {
        dev.elysia.client.nvg.render.RenderUtil.drawRoundedRectVariedWithBlur(
                x, y, width, height, color.getRGB(), radiusTL, radiusTR, radiusBR, radiusBL);
    }
}
