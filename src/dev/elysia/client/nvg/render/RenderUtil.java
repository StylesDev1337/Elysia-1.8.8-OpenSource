package dev.elysia.client.nvg.render;

import dev.elysia.client.nvg.NanoVGHelper;
import dev.elysia.client.nvg.NanoVGQueue;
import dev.elysia.client.nvg.font.Font;
import dev.elysia.client.nvg.font.Fonts;
import dev.elysia.client.nvg.render.shader.ShaderUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Timer;
import net.minecraft.util.Vec3;
import org.lwjgl.BufferUtils;
import org.lwjgl.nanovg.NanoVG;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;
import org.lwjgl.util.glu.GLU;

import java.awt.Color;
import java.io.InputStream;
import java.util.Scanner;

import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL11.GL_BLEND;
import static org.lwjgl.opengl.GL11.GL_DEPTH_TEST;
import static org.lwjgl.opengl.GL11.GL_TEXTURE_2D;
import static org.lwjgl.opengl.GL11.glColor4f;
import static org.lwjgl.opengl.GL11.glDepthMask;
import static org.lwjgl.opengl.GL11.glDisable;
import static org.lwjgl.opengl.GL11.glEnable;
import static org.lwjgl.opengl.GL11.glLineWidth;

/**
 * 统一渲染入口 —— 一层包着 NanoVG 的壳子。
 *
 * <p>所有 GUI / HUD 绘制都走这里。方法内部不再直接画，而是把绘制指令
 * 提交到 {@link NanoVGQueue}：裸 GL 的（Blur、贴图）进 GL 队列，矢量的
 * （矩形 / 圆 / 文字 / SVG）进 NVG 队列，每帧由 EntityRenderer 末尾
 * {@code NanoVGQueue.flush()} 统一开一个 nvg 帧画完。
 *
 * <p>坐标系：和 GuiScreen 一致，(0,0) 在左上角，单位是"逻辑像素"。
 * 颜色：ARGB，Java 的 int 是 0xAARRGGBB。
 *
 * <p>字体与 SVG 也封装在这里：{@link #drawString} 系列走 NanoVG 文字
 * （OneConfig 的 Inter / Harmony 字体），{@link #drawSvg} 走 NanoVG 的
 * SVG 矢量绘制（从 /assets/hazel/svg/ 读取）。
 */
public final class RenderUtil {

    private static final Minecraft mc = Minecraft.getMinecraft();

    // ============================================================
    //  字体
    // ============================================================

    /** HUD 常规字重：Space Grotesk Medium，正文 / 数值统一用它。 */
    public static final Font FONT_REGULAR = Fonts.SPACE_GROTESK_MEDIUM;
    /** HUD 强调字重：Space Grotesk Bold（精简后只有 Medium / Bold 两档）。 */
    public static final Font FONT_SEMIBOLD = Fonts.SPACE_GROTESK_BOLD;
    /** HUD 粗体：Space Grotesk Bold，用于水印与卡片标题。 */
    public static final Font FONT_BOLD = Fonts.SPACE_GROTESK_BOLD;

    private RenderUtil() {}

    // ============================================================
    //  GUI Scale
    // ============================================================

    private static ScaledResolution cachedSR;
    private static int lastDisplayW = -1;
    private static int lastDisplayH = -1;
    private static int lastGuiScaleSetting = -1;

    private static ScaledResolution sr() {
        if (cachedSR == null
                || mc.displayWidth != lastDisplayW
                || mc.displayHeight != lastDisplayH
                || mc.gameSettings.guiScale != lastGuiScaleSetting) {
            cachedSR = new ScaledResolution(mc);
            lastDisplayW = mc.displayWidth;
            lastDisplayH = mc.displayHeight;
            lastGuiScaleSetting = mc.gameSettings.guiScale;
        }
        return cachedSR;
    }

    /** 当前 GUI Scale。没有游戏实例时（如离线测试）返回 1。 */
    public static int getGuiScale() {
        if (mc == null || mc.displayWidth <= 0 || mc.displayHeight <= 0) return 1;
        return sr().getScaleFactor();
    }

    // ============================================================
    //  NanoVG 颜色小工具
    // ============================================================

    private static org.lwjgl.nanovg.NVGColor allocColor(int argb) {
        org.lwjgl.nanovg.NVGColor c = org.lwjgl.nanovg.NVGColor.calloc();
        NanoVG.nvgRGBA(
                (byte) ((argb >> 16) & 0xFF),
                (byte) ((argb >> 8) & 0xFF),
                (byte) (argb & 0xFF),
                (byte) ((argb >>> 24) & 0xFF), c);
        return c;
    }

    private static void nvgFill(long vg, int color) {
        org.lwjgl.nanovg.NVGColor c = allocColor(color);
        NanoVG.nvgFillColor(vg, c);
        c.free();
    }

    private static void nvgStroke(long vg, int color) {
        org.lwjgl.nanovg.NVGColor c = allocColor(color);
        NanoVG.nvgStrokeColor(vg, c);
        c.free();
    }

    // ============================================================
    //  基础矩形
    // ============================================================

    /** 填充矩形。ARGB 颜色。 */
    public static void drawRect(float x, float y, float w, float h, int color) {
        if (w <= 0 || h <= 0 || (color >>> 24) == 0) return;
        NanoVGQueue.nvg(() -> {
            long vg = NanoVGQueue.vg();
            NanoVG.nvgBeginPath(vg);
            NanoVG.nvgRect(vg, x, y, w, h);
            nvgFill(vg, color);
            NanoVG.nvgFill(vg);
        });
    }

    public static void drawRect(double x, double y, double w, double h, int color) {
        drawRect((float) x, (float) y, (float) w, (float) h, color);
    }

    /** 带 alpha 缩放的矩形 */
    public static void drawRect(float x, float y, float w, float h, int color, float alphaMul) {
        drawRect(x, y, w, h, withAlpha(color, alphaMul));
    }

    // ============================================================
    //  圆角矩形
    // ============================================================

    /** 填充圆角矩形。 */
    public static void drawRoundedRect(float x, float y, float w, float h,
                                       float radius, int color) {
        if (w <= 0 || h <= 0 || (color >>> 24) == 0) return;
        NanoVGQueue.nvg(() -> {
            long vg = NanoVGQueue.vg();
            NanoVG.nvgBeginPath(vg);
            NanoVG.nvgRoundedRect(vg, x, y, w, h, Math.max(0f, radius));
            nvgFill(vg, color);
            NanoVG.nvgFill(vg);
        });
    }

    /**
     * 圆角矩形描边：先填 fill 色，再用 thickness 宽的 outline 色描一圈。
     * fillColor 传 0（alpha 0）就是纯描边。
     */
    public static void drawRoundedOutline(float x, float y, float w, float h,
                                          float radius, float thickness,
                                          int fillColor, int outlineColor) {
        if (w <= 0 || h <= 0) return;
        NanoVGQueue.nvg(() -> {
            long vg = NanoVGQueue.vg();
            if ((fillColor >>> 24) != 0) {
                NanoVG.nvgBeginPath(vg);
                NanoVG.nvgRoundedRect(vg, x, y, w, h, Math.max(0f, radius));
                nvgFill(vg, fillColor);
                NanoVG.nvgFill(vg);
            }
            NanoVG.nvgBeginPath(vg);
            NanoVG.nvgRoundedRect(vg, x + thickness / 2f, y + thickness / 2f,
                    Math.max(1f, w - thickness), Math.max(1f, h - thickness), Math.max(0f, radius));
            nvgStroke(vg, outlineColor);
            NanoVG.nvgStrokeWidth(vg, Math.max(0.1f, thickness));
            NanoVG.nvgStroke(vg);
        });
    }

    // ============================================================
    //  柔和阴影 / 柔化描边
    // ============================================================

    /**
     * NanoVG 的 box gradient 阴影：画在矩形外侧（中间挖空），用来代替硬描边，
     * 让面板 / 卡片边缘更柔和。
     *
     * @param blur   羽化半径
     * @param spread 向外扩散量
     * @param radius 圆角半径
     */
    public static void drawDropShadow(float x, float y, float w, float h,
                                      float blur, float spread, float radius) {
        drawDropShadow(x, y, w, h, blur, spread, radius, 0x80000000);
    }

    /** 指定阴影颜色（ARGB）。 */
    public static void drawDropShadow(float x, float y, float w, float h,
                                      float blur, float spread, float radius, int argb) {
        if (w <= 0 || h <= 0 || (argb >>> 24) == 0) return;
        NanoVGQueue.nvg(() -> NanoVGHelper.INSTANCE.drawDropShadow(
                NanoVGQueue.vg(), x, y, w, h, blur, spread, radius,
                new Color((argb >> 16) & 0xFF, (argb >> 8) & 0xFF,
                        argb & 0xFF, (argb >>> 24) & 0xFF)));
    }

    // ============================================================
    //  渐变矩形
    // ============================================================

    /**
     * 四角渐变矩形。
     * @param c1 左上 @param c2 左下 @param c3 右下 @param c4 右上
     */
    public static void drawGradientRect(float x, float y, float w, float h,
                                        int c1, int c2, int c3, int c4) {
        if (w <= 0 || h <= 0) return;
        NanoVGQueue.nvg(() -> {
            long vg = NanoVGQueue.vg();
            NanoVG.nvgBeginPath(vg);
            NanoVG.nvgRect(vg, x, y, w, h);
            // 用上→下的线性渐变近似四角渐变：顶行 = c1/c4 混合，底行 = c2/c3 混合
            int top = interpolateColor(c1, c4, 0.5f);
            int bottom = interpolateColor(c2, c3, 0.5f);
            org.lwjgl.nanovg.NVGColor cTop = allocColor(top);
            org.lwjgl.nanovg.NVGColor cBottom = allocColor(bottom);
            org.lwjgl.nanovg.NVGPaint paint = linearPaint(vg, x, y, x, y + h, cTop, cBottom);
            NanoVG.nvgFillPaint(vg, paint);
            NanoVG.nvgFill(vg);
            cTop.free();
            cBottom.free();
            paint.free();
        });
    }

    private static org.lwjgl.nanovg.NVGPaint linearPaint(long vg, float x1, float y1,
                                                         float x2, float y2,
                                                         org.lwjgl.nanovg.NVGColor c1,
                                                         org.lwjgl.nanovg.NVGColor c2) {
        org.lwjgl.nanovg.NVGPaint paint = org.lwjgl.nanovg.NVGPaint.calloc();
        NanoVG.nvgLinearGradient(vg, x1, y1, x2, y2, c1, c2, paint);
        return paint;
    }

    /** 水平渐变：左 c1 → 右 c2 */
    public static void drawHorizontalGradient(float x, float y, float w, float h,
                                              int c1, int c2) {
        if (w <= 0 || h <= 0) return;
        NanoVGQueue.nvg(() -> {
            long vg = NanoVGQueue.vg();
            NanoVG.nvgBeginPath(vg);
            NanoVG.nvgRect(vg, x, y, w, h);
            org.lwjgl.nanovg.NVGColor a = allocColor(c1);
            org.lwjgl.nanovg.NVGColor b = allocColor(c2);
            org.lwjgl.nanovg.NVGPaint paint = linearPaint(vg, x, y, x + w, y, a, b);
            NanoVG.nvgFillPaint(vg, paint);
            NanoVG.nvgFill(vg);
            a.free();
            b.free();
            paint.free();
        });
    }

    /** 垂直渐变：上 c1 → 下 c2 */
    public static void drawVerticalGradient(float x, float y, float w, float h,
                                            int c1, int c2) {
        if (w <= 0 || h <= 0) return;
        NanoVGQueue.nvg(() -> {
            long vg = NanoVGQueue.vg();
            NanoVG.nvgBeginPath(vg);
            NanoVG.nvgRect(vg, x, y, w, h);
            org.lwjgl.nanovg.NVGColor a = allocColor(c1);
            org.lwjgl.nanovg.NVGColor b = allocColor(c2);
            org.lwjgl.nanovg.NVGPaint paint = linearPaint(vg, x, y, x, y + h, a, b);
            NanoVG.nvgFillPaint(vg, paint);
            NanoVG.nvgFill(vg);
            a.free();
            b.free();
            paint.free();
        });
    }

    // ============================================================
    //  边框
    // ============================================================

    /** 空心矩形边框 */
    public static void drawBorder(float x, float y, float w, float h,
                                  float thickness, int color) {
        // 上
        drawRect(x, y, w, thickness, color);
        // 下
        drawRect(x, y + h - thickness, w, thickness, color);
        // 左
        drawRect(x, y + thickness, thickness, h - thickness * 2, color);
        // 右
        drawRect(x + w - thickness, y + thickness,
                thickness, h - thickness * 2, color);
    }

    /** 填充 + 边框 */
    public static void drawBorderedRect(float x, float y, float w, float h,
                                        float thickness, int fill, int border) {
        drawRect(x, y, w, h, fill);
        drawBorder(x, y, w, h, thickness, border);
    }

    // ============================================================
    //  圆形
    // ============================================================

    /** 实心圆（NanoVG 矢量，天然抗锯齿）。 */
    public static void drawCircle(float cx, float cy, float radius, int color) {
        if (radius <= 0f || (color >>> 24) == 0) return;
        NanoVGQueue.nvg(() -> {
            long vg = NanoVGQueue.vg();
            NanoVG.nvgBeginPath(vg);
            NanoVG.nvgCircle(vg, cx, cy, radius);
            nvgFill(vg, color);
            NanoVG.nvgFill(vg);
        });
    }

    /** 空心圆环。thickness 是环宽。 */
    public static void drawCircleOutline(float cx, float cy, float radius,
                                         float thickness, int color) {
        if (radius <= 0f || thickness <= 0f) return;
        NanoVGQueue.nvg(() -> {
            long vg = NanoVGQueue.vg();
            NanoVG.nvgBeginPath(vg);
            NanoVG.nvgCircle(vg, cx, cy, Math.max(0.1f, radius - thickness / 2f));
            nvgStroke(vg, color);
            NanoVG.nvgStrokeWidth(vg, thickness);
            NanoVG.nvgStroke(vg);
        });
    }

    public static void drawCircleSmooth(float cx, float cy, float radius, int color) {
        drawRoundedRect(cx - radius, cy - radius, radius * 2, radius * 2, radius, color);
    }

    public static void drawCircleOutlineSmooth(float cx, float cy, float radius,
                                               float thickness, int color) {
        drawCircleOutline(cx, cy, radius, thickness, color);
    }

    // ============================================================
    //  三角形 / 线段
    // ============================================================

    public static void drawTriangle(float x1, float y1, float x2, float y2,
                                    float x3, float y3, int color) {
        NanoVGQueue.nvg(() -> {
            long vg = NanoVGQueue.vg();
            NanoVG.nvgBeginPath(vg);
            NanoVG.nvgMoveTo(vg, x1, y1);
            NanoVG.nvgLineTo(vg, x2, y2);
            NanoVG.nvgLineTo(vg, x3, y3);
            NanoVG.nvgClosePath(vg);
            nvgFill(vg, color);
            NanoVG.nvgFill(vg);
        });
    }

    /** 线段（Scaffold 进度面板等）。 */
    public static void drawLine(float x1, float y1, float x2, float y2,
                                float stroke, int color) {
        if ((color >>> 24) == 0) return;
        NanoVGQueue.nvg(() -> {
            long vg = NanoVGQueue.vg();
            NanoVG.nvgBeginPath(vg);
            NanoVG.nvgMoveTo(vg, x1, y1);
            NanoVG.nvgLineTo(vg, x2, y2);
            nvgStroke(vg, color);
            NanoVG.nvgStrokeWidth(vg, Math.max(0.5f, stroke));
            NanoVG.nvgLineCap(vg, NanoVG.NVG_ROUND);
            NanoVG.nvgStroke(vg);
        });
    }

    /**
     * 正弦波浪线：起点 (startX, centerY)，向右延伸 length px，振幅 amp、波长 period。
     *
     * <p>整条曲线用<b>单条 NanoVG 路径</b>一次性描边：采样步长按波长自适应
     * （约 0.34px，每周期 64 点）+ 圆头圆角连接。相比逐段 {@link #drawLine}：
     * 没有折角，也不会因为相邻线段半透明描边互相重叠而在接缝处叠色变亮，
     * 高 GUI Scale 下曲线依然顺滑。
     */
    public static void drawWave(float startX, float centerY, float length,
                                float amp, float period, float stroke, int color) {
        if (length <= 0.01f || (color >>> 24) == 0 || period <= 0.01f) return;
        final float step = Math.max(0.25f, Math.min(1f, period / 64f));
        final double twoPi = Math.PI * 2.0;
        NanoVGQueue.nvg(() -> {
            long vg = NanoVGQueue.vg();
            NanoVG.nvgBeginPath(vg);
            NanoVG.nvgMoveTo(vg, startX, centerY);
            for (float d = step; d < length; d += step) {
                float py = centerY - (float) Math.sin((d / period) * twoPi) * amp;
                NanoVG.nvgLineTo(vg, startX + d, py);
            }
            float endY = centerY - (float) Math.sin((length / period) * twoPi) * amp;
            NanoVG.nvgLineTo(vg, startX + length, endY);
            nvgStroke(vg, color);
            NanoVG.nvgStrokeWidth(vg, Math.max(0.5f, stroke));
            NanoVG.nvgLineCap(vg, NanoVG.NVG_ROUND);
            NanoVG.nvgLineJoin(vg, NanoVG.NVG_ROUND);
            NanoVG.nvgStroke(vg);
        });
    }

    // ============================================================
    //  Scissor（嵌套安全：save/intersect/restore）
    // ============================================================

    /** 开启裁剪（支持嵌套，与 disableScissor 成对）。 */
    public static void enableScissor(float x, float y, float w, float h) {
        if (w <= 0 || h <= 0) return;
        NanoVGQueue.nvg(() -> {
            long vg = NanoVGQueue.vg();
            NanoVG.nvgSave(vg);
            NanoVG.nvgIntersectScissor(vg, x, y, w, h);
        });
    }

    public static void disableScissor() {
        NanoVGQueue.nvg(() -> NanoVG.nvgRestore(NanoVGQueue.vg()));
    }

    // ============================================================
    //  文字（封装进 RenderUtil，走 NanoVG）
    // ============================================================

    /** NanoVGHelper.drawText 的 y 是文字垂直中线，这里统一换算成"顶部 y"。 */
    private static void drawTextImpl(String text, float x, float y, int color,
                                     float size, Font font, boolean shadow) {
        if (text == null || text.isEmpty()) return;
        float half = getTextHeight(size, font) / 2f;
        NanoVGQueue.nvg(() -> {
            long vg = NanoVGQueue.vg();
            if (shadow) {
                NanoVGHelper.INSTANCE.drawText(vg, text, x + 1f, y + half + 1f, 0xFF000000, size, font);
            }
            NanoVGHelper.INSTANCE.drawText(vg, text, x, y + half, color, size, font);
        });
    }

    /** 画文字（12px 常规字重，顶部对齐）。 */
    public static void drawString(String text, float x, float y, int color) {
        drawTextImpl(text, x, y, color, 12f, FONT_REGULAR, false);
    }

    public static void drawString(String text, float x, float y, int color, float size) {
        drawTextImpl(text, x, y, color, size, FONT_REGULAR, false);
    }

    public static void drawString(String text, float x, float y, int color,
                                  float size, boolean shadow) {
        drawTextImpl(text, x, y, color, size, FONT_REGULAR, shadow);
    }

    public static void drawString(String text, float x, float y, int color,
                                  float size, Font font, boolean shadow) {
        drawTextImpl(text, x, y, color, size, font, shadow);
    }

    public static void drawStringWithShadow(String text, float x, float y, int color) {
        drawTextImpl(text, x, y, color, 12f, FONT_REGULAR, true);
    }

    public static void drawStringWithShadow(String text, float x, float y, int color, float size) {
        drawTextImpl(text, x, y, color, size, FONT_REGULAR, true);
    }

    /** 画带 § 格式化代码的文字（计分板行 / 聊天组件）。 */
    public static void drawStringFormatted(String text, float x, float y, int color,
                                           float size, boolean shadow) {
        drawStringFormatted(text, x, y, color, size, shadow, FONT_REGULAR);
    }

    /** 画带 § 格式化代码的文字，可指定字体（与 measure 用同一字体，宽度才一致）。 */
    public static void drawStringFormatted(String text, float x, float y, int color,
                                           float size, boolean shadow, Font font) {
        if (text == null || text.isEmpty()) return;
        float half = getTextHeight(size, font) / 2f;
        NanoVGQueue.nvg(() -> {
            long vg = NanoVGQueue.vg();
            if (shadow) {
                NanoVGHelper.INSTANCE.drawTextWithFormatting(vg, text, x + 1f, y + half + 1f, 0xFF000000, size, font);
            }
            NanoVGHelper.INSTANCE.drawTextWithFormatting(vg, text, x, y + half, color, size, font);
        });
    }

    /** 画文字，y 是文字垂直中线（灵动岛用）。 */
    public static void drawStringVCentered(String text, float x, float centerY,
                                           int color, float size) {
        drawTextImpl(text, x, centerY - getTextHeight(size, FONT_REGULAR) / 2f,
                color, size, FONT_REGULAR, false);
    }

    public static void drawStringVCentered(String text, float x, float centerY,
                                           int color, float size, Font font) {
        drawTextImpl(text, x, centerY - getTextHeight(size, font) / 2f,
                color, size, font, false);
    }

    public static void drawStringVCentered(String text, float x, float centerY,
                                           int color, float size, boolean shadow) {
        drawTextImpl(text, x, centerY - getTextHeight(size, FONT_REGULAR) / 2f,
                color, size, FONT_REGULAR, shadow);
    }

    /** 水平居中。 */
    public static void drawCenteredString(String text, float centerX, float y,
                                          int color, float size) {
        drawString(text, centerX - getStringWidth(text, size) / 2f, y, color, size);
    }

    /** 文字宽度（可在任意时刻调用，不开帧）。 */
    public static float getStringWidth(String text, float size) {
        return getStringWidth(text, size, FONT_REGULAR);
    }

    public static float getStringWidth(String text, float size, Font font) {
        if (text == null || text.isEmpty()) return 0f;
        return NanoVGHelper.INSTANCE.getTextWidth(NanoVGQueue.vg(), text, size, font);
    }

    /** 文字高度（行高）。 */
    public static float getStringHeight(float size) {
        return getTextHeight(size, FONT_REGULAR);
    }

    public static float getTextHeight(float size, Font font) {
        return NanoVGHelper.INSTANCE.getTextHeight(NanoVGQueue.vg(), size, font);
    }

    // ============================================================
    //  SVG（封装进 RenderUtil，走 NanoVG 矢量绘制）
    // ============================================================

    private static final String SVG_ROOT = "/client/svg/";

    /** 正方形绘制。资源路径相对 /assets/hazel/svg/，如 "logo.svg"。 */
    public static void drawSvg(String resource, float x, float y, float size, int color) {
        drawSvg(resource, x, y, size, size, color);
    }

    public static void drawSvg(String resource, float x, float y, float w, float h, int color) {
        if (w <= 0 || h <= 0 || (color >>> 24) == 0) return;
        String path = resource.startsWith("/") ? resource : SVG_ROOT + resource;
        // === OneConfig (Hazel port): 传 GUI scale，让 SVG 以 像素尺寸*w*gs 光栅化，
        // 否则按 1x 栅格化后会被 nvg 帧的 guiScale 放大 → 模糊
        NanoVGQueue.nvg(() ->
                NanoVGHelper.INSTANCE.drawSvg(NanoVGQueue.vg(), path, x, y, w, h, color, Math.max(1f, getGuiScale())));
    }

    /** 等比缩放进 box（保持纵横比居中）。 */
    public static void drawSvgFit(String resource, float x, float y, float boxW, float boxH, int color) {
        float[] size = svgIntrinsicSize(resource);
        if (size == null || size[0] <= 0 || size[1] <= 0) {
            drawSvg(resource, x, y, boxW, boxH, color);
            return;
        }
        float scale = Math.min(boxW / size[0], boxH / size[1]);
        float w = size[0] * scale;
        float h = size[1] * scale;
        drawSvg(resource, x + (boxW - w) / 2f, y + (boxH - h) / 2f, w, h, color);
    }

    /** 水平居中。 */
    public static void drawSvgCentered(String resource, float centerX, float y,
                                       float w, float h, int color) {
        drawSvg(resource, centerX - w / 2f, y, w, h, color);
    }

    /** 读取 SVG 根元素的宽高（viewBox 优先），失败返回 null。 */
    private static float[] svgIntrinsicSize(String resource) {
        String path = resource.startsWith("/") ? resource : SVG_ROOT + resource;
        try (InputStream in = RenderUtil.class.getResourceAsStream(path);
             Scanner sc = new Scanner(in, "UTF-8")) {
            sc.useDelimiter("\\A");
            if (!sc.hasNext()) return null;
            String svg = sc.next();
            // viewBox="minX minY width height" —— 宽高是第 3、4 个数，不是前两个坐标
            java.util.regex.Matcher vb = java.util.regex.Pattern
                    .compile("viewBox\\s*=\\s*\"\\s*([\\d.]+)[\\s,]+([\\d.]+)[\\s,]+([\\d.]+)[\\s,]+([\\d.]+)\\s*\"").matcher(svg);
            if (vb.find()) return new float[]{Float.parseFloat(vb.group(3)), Float.parseFloat(vb.group(4))};
            // 兼容 width="800px" 这类带单位的写法
            java.util.regex.Matcher wh = java.util.regex.Pattern
                    .compile("width\\s*=\\s*\"([\\d.]+)(?:px)?\"[\\s\\S]*?height\\s*=\\s*\"([\\d.]+)(?:px)?\"").matcher(svg);
            if (wh.find()) return new float[]{Float.parseFloat(wh.group(1)), Float.parseFloat(wh.group(2))};
        } catch (Exception ignored) {
        }
        return null;
    }

    // ============================================================
    //  图片（裸 GL，走 GL 队列）
    // ============================================================

    /** 绘制图片（拉伸到 x,y,w,h） */
    public static void drawImage(ResourceLocation res, float x, float y, float w, float h) {
        NanoVGQueue.gl(() -> {
            BlurRenderer.invalidateFrame();
            GlStateManager.color(1f, 1f, 1f, 1f);
            mc.getTextureManager().bindTexture(res);
            Gui.drawModalRectWithCustomSizedTexture((int) x, (int) y, 0, 0,
                    (int) w, (int) h, w, h);
        });
    }

    /** 绘制图片带颜色 */
    public static void drawImage(ResourceLocation res, float x, float y, float w, float h, int color) {
        NanoVGQueue.gl(() -> {
            BlurRenderer.invalidateFrame();
            GlStateManager.color((color >> 16 & 0xFF) / 255f,
                    (color >> 8 & 0xFF) / 255f,
                    (color & 0xFF) / 255f,
                    (color >>> 24 & 0xFF) / 255f);
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                    GL11.GL_ONE, GL11.GL_ZERO);
            mc.getTextureManager().bindTexture(res);
            Gui.drawModalRectWithCustomSizedTexture((int) x, (int) y, 0, 0,
                    (int) w, (int) h, w, h);
            GlStateManager.color(1f, 1f, 1f, 1f);
        });
    }

    /** 指定 UV 范围画一块纹理矩形（Ethereal 移植）。 */
    public static void drawTexturedRect(float x, float y, float w, float h,
                                        float u0, float v0, float u1, float v1,
                                        int textureId) {
        if (w <= 0 || h <= 0) return;
        NanoVGQueue.gl(() -> {
            BlurRenderer.invalidateFrame();
            GlStateManager.enableBlend();
            GlStateManager.enableTexture2D();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            GlStateManager.bindTexture(textureId);

            Tessellator tess = Tessellator.getInstance();
            WorldRenderer wr = tess.getWorldRenderer();
            wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);

            wr.pos(x, y + h, 0).tex(u0, v1).endVertex();
            wr.pos(x + w, y + h, 0).tex(u1, v1).endVertex();
            wr.pos(x + w, y, 0).tex(u1, v0).endVertex();
            wr.pos(x, y, 0).tex(u0, v0).endVertex();

            tess.draw();

            GlStateManager.disableBlend();
        });
    }

    // ============================================================
    //  Blur（保留：裸 GL 管线，走 GL 队列，先于 nvg 帧执行）
    // ============================================================

    /**
     * 圆角毛玻璃背景。模糊走 {@link BlurRenderer} 的现场区域拷贝管线；
     * FBO / shader 不可用时回退为半透明圆角矩形。
     *
     * @return true 表示会画模糊（GL 队列已提交），false 表示回退纯色底
     */
    public static boolean drawBlurBackground(float x, float y, float w, float h,
                                             float radius, int fallbackColor) {
        boolean blurred = BlurRenderer.isAvailable();
        if (blurred) {
            NanoVGQueue.gl(() -> BlurRenderer.render(x, y, w, h, radius));
        }
        if (!blurred) {
            drawRoundedRect(x, y, w, h, radius, fallbackColor);
        }
        return blurred;
    }

    /** 圆角毛玻璃面板：先画模糊背景，再叠一层半透明色。 */
    public static void drawRoundedRectWithBlur(float x, float y, float w, float h,
                                               float radius, int color) {
        if (BlurRenderer.isAvailable()) {
            NanoVGQueue.gl(() -> BlurRenderer.render(x, y, w, h, radius));
        }
        drawRoundedRect(x, y, w, h, radius,
                BlurRenderer.isAvailable() ? color
                        : withAlpha(color, 1f));
    }

    // ============================================================
    //  颜色工具（纯函数，即时返回）
    // ============================================================

    /** 线性插值两个颜色 */
    public static int interpolateColor(int c1, int c2, float t) {
        t = Math.max(0f, Math.min(1f, t));

        int a1 = (c1 >>> 24) & 0xFF, r1 = (c1 >> 16) & 0xFF,
                g1 = (c1 >> 8) & 0xFF,  b1 = c1 & 0xFF;
        int a2 = (c2 >>> 24) & 0xFF, r2 = (c2 >> 16) & 0xFF,
                g2 = (c2 >> 8) & 0xFF,  b2 = c2 & 0xFF;

        int a = (int) (a1 + (a2 - a1) * t);
        int r = (int) (r1 + (r2 - r1) * t);
        int g = (int) (g1 + (g2 - g1) * t);
        int b = (int) (b1 + (b2 - b1) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** 用 scale 缩放颜色 alpha（0~1） */
    public static int withAlpha(int color, float scale) {
        int a = (int) (((color >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, scale)));
        return (a << 24) | (color & 0xFFFFFF);
    }

    /** 替换 alpha（0~255） */
    public static int setAlpha(int color, int alpha) {
        return ((alpha & 0xFF) << 24) | (color & 0xFFFFFF);
    }

    /** 从 HSB 生成颜色 */
    public static int fromHSB(float hue, float saturation, float brightness, int alpha) {
        int rgb = Color.HSBtoRGB(hue, saturation, brightness) & 0xFFFFFF;
        return ((alpha & 0xFF) << 24) | rgb;
    }

    /** 彩虹色（用于循环动画） */
    public static int rainbow(int delay, float saturation, float brightness) {
        double hue = (System.currentTimeMillis() + delay) / 20.0;
        return fromHSB((float) ((hue % 360) / 360.0), saturation, brightness, 255);
    }

    public static int rainbow() {
        return rainbow(0, 0.55f, 0.9f);
    }

    /** 纯饱和彩虹（颜色更艳）。 */
    public static int rainbowVivid() {
        return rainbow(0, 1f, 1f);
    }

    /** 柔和彩虹（偏灰、适合背景文字）。 */
    public static int rainbowSoft() {
        return rainbow(0, 0.35f, 0.85f);
    }

    /** {@link #rainbowSoft()} 的别名。 */
    public static int softRainbow() {
        return rainbowSoft();
    }

    /** 变暗（0.0=全黑，1.0=原色） */
    public static int darker(int color, float factor) {
        int a = (color >>> 24) & 0xFF;
        int r = (int) (((color >> 16) & 0xFF) * factor);
        int g = (int) (((color >>  8) & 0xFF) * factor);
        int b = (int) (( color        & 0xFF) * factor);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    // ============================================================
    //  彩虹 / 渐变字体（移植自 exhibition 的 HUD 彩虹算法）
    // ============================================================

    /**
     * HSV → RGB 整数（ARGB，alpha=255）。等价于 exhibition 里用的 MathHelper.hsvToRGB。
     * h/s/v 都在 0..1 范围内（超出会自动取模/钳制）。
     */
    public static int hsvToRGB(float h, float s, float v) {
        h = h - (float) Math.floor(h);          // 取模到 [0,1)
        s = Math.max(0f, Math.min(1f, s));
        v = Math.max(0f, Math.min(1f, v));
        return 0xFF000000 | (Color.HSBtoRGB(h, s, v) & 0xFFFFFF);
    }

    /**
     * 两色线性插值（exhibition 的 getFadeHex）。
     * ratio=0 → c1，ratio=1 → c2。
     *
     * <p>alpha 同样参与插值；两色都不带 alpha（RGB-only，如 0xFFFFFF）时视为不透明。
     * 以前这里直接丢掉 alpha 字节，NanoVG 按 alpha=0 画 → 文字全透明。
     */
    public static int fadeColor(int c1, int c2, double ratio) {
        int a = c1 >> 24 & 0xFF;
        int r = c1 >> 16 & 0xFF;
        int g = c1 >> 8 & 0xFF;
        int b = c1 & 0xFF;
        int a2 = c2 >> 24 & 0xFF;
        int r2 = c2 >> 16 & 0xFF;
        int g2 = c2 >> 8 & 0xFF;
        int b2 = c2 & 0xFF;
        if (a == 0 && a2 == 0) { // RGB-only 输入按不透明处理
            a = 255;
            a2 = 255;
        }
        a += (int) ((a2 - a) * ratio);
        r += (int) ((r2 - r) * ratio);
        g += (int) ((g2 - g) * ratio);
        b += (int) ((b2 - b) * ratio);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /**
     * 画逐字符彩虹文字（exhibition Rainbow 风格）：每个字符 hue 递增，
     * 整体随时间滚动。等价于 hsvToRGB((h/255)%1, 0.55f, 0.9f) 的封装。
     *
     * @param text     文本
     * @param x        起点 x（顶部对齐）
     * @param y        起点 y
     * @param size     字号
     * @param speed    滚动速度（ms/hue，越小越快；默认约 20）
     * @param sat      饱和度（exhibition 用 0.55f）
     * @param bright   亮度（exhibition 用 0.9f）
     */
    public static void drawRainbowString(String text, float x, float y, float size,
                                         long speed, float sat, float bright) {
        drawRainbowString(text, x, y, size, speed, sat, bright, FONT_REGULAR, false);
    }

    public static void drawRainbowString(String text, float x, float y, float size,
                                         long speed, float sat, float bright,
                                         Font font, boolean shadow) {
        if (text == null || text.isEmpty()) return;
        float cursor = x;
        long now = System.currentTimeMillis();
        float baseHue = speed <= 0 ? (now / 20f) : (now / (float) speed);
        for (int i = 0; i < text.length(); i++) {
            String ch = String.valueOf(text.charAt(i));
            if (ch.equals(" ")) {
                cursor += getStringWidth(ch, size, font);
                continue;
            }
            float hue = (baseHue + i * 0.045f) / 255f;
            int color = hsvToRGB(hue, sat, bright);
            drawTextImpl(ch, cursor, y, color, size, font, shadow);
            cursor += getStringWidth(ch, size, font);
        }
    }

    /** 默认参数的彩虹字（sat=0.55, bright=0.9, speed=20）。 */
    public static void drawRainbowString(String text, float x, float y, float size) {
        drawRainbowString(text, x, y, size, 20L, 0.55f, 0.9f);
    }

    /**
     * 画逐字符横向渐变文字：从 c1 平滑过渡到 c2。
     */
    public static void drawGradientString(String text, float x, float y, float size,
                                          int c1, int c2) {
        drawGradientString(text, x, y, size, c1, c2, FONT_REGULAR, false);
    }

    public static void drawGradientString(String text, float x, float y, float size,
                                          int c1, int c2, Font font, boolean shadow) {
        if (text == null || text.isEmpty()) return;
        int last = Math.max(1, text.length() - 1);
        float cursor = x;
        for (int i = 0; i < text.length(); i++) {
            String ch = String.valueOf(text.charAt(i));
            int color = fadeColor(c1, c2, i / (double) last);
            drawTextImpl(ch, cursor, y, color, size, font, shadow);
            cursor += getStringWidth(ch, size, font);
        }
    }

    /**
     * 画 Fade 文字（exhibition Fade 风格）：在两个颜色间随呼吸节奏来回插值。
     * 用系统时间驱动，不依赖玩家/tick，任何界面都能用。
     *
     * @param periodMs 一个完整来回的周期（毫秒）
     */
    public static void drawFadeString(String text, float x, float y, float size,
                                      int c1, int c2, long periodMs) {
        double phase = ((System.currentTimeMillis() % periodMs) / (double) periodMs) * 2.0;
        double ratio = phase <= 1.0 ? phase : 2.0 - phase; // 三角波 0→1→0
        int color = fadeColor(c1, c2, ratio);
        drawString(text, x, y, color, size);
    }

    /** Fade 默认周期 2000ms，暗色为基色的 60%（对齐 exhibition）。 */
    public static void drawFadeString(String text, float x, float y, float size, int baseColor) {
        int dark = darker(baseColor, 0.6f);
        drawFadeString(text, x, y, size, dark, baseColor, 2000L);
    }

    /**
     * 单行彩虹字的总宽度（逐字符宽度累加，和 drawRainbowString 的排布一致）。
     */
    public static float getRainbowStringWidth(String text, float size) {
        if (text == null || text.isEmpty()) return 0f;
        float w = 0f;
        for (int i = 0; i < text.length(); i++) {
            w += getStringWidth(String.valueOf(text.charAt(i)), size, FONT_REGULAR);
        }
        return w;
    }

    // 追加
    // ---------- 四角不同半径圆角矩形 ----------
    /** 四角独立半径的圆角矩形。 */
    public static void drawRoundedRectVaried(float x, float y, float w, float h,
                                             int color,
                                             float rTL, float rTR, float rBR, float rBL) {
        if (w <= 0 || h <= 0 || (color >>> 24) == 0) return;
        NanoVGQueue.nvg(() -> {
            long vg = NanoVGQueue.vg();
            NanoVG.nvgBeginPath(vg);
            NanoVG.nvgRoundedRectVarying(vg, x, y, w, h, rTL, rTR, rBR, rBL);
            nvgFill(vg, color);
            NanoVG.nvgFill(vg);
        });
    }

    // ---------- 空心圆角矩形（thickness 描边，无填充） ----------
    /** 纯空心圆角矩形（等价 drawRoundedOutline 的 fillColor=0 场景）。 */
    public static void drawHollowRoundRect(float x, float y, float w, float h,
                                           int color, float radius, float thickness) {
        if (w <= 0 || h <= 0 || thickness <= 0f) return;
        NanoVGQueue.nvg(() -> {
            long vg = NanoVGQueue.vg();
            NanoVG.nvgBeginPath(vg);
            NanoVG.nvgRoundedRect(vg, x + thickness / 2f, y + thickness / 2f,
                    Math.max(1f, w - thickness), Math.max(1f, h - thickness),
                    Math.max(0f, radius));
            nvgStroke(vg, color);
            NanoVG.nvgStrokeWidth(vg, thickness);
            NanoVG.nvgStroke(vg);
        });
    }

    // ---------- Direction 版渐变 ----------
    /** 按方向绘制线性渐变矩形。 */
    public static void drawGradientRect(float x, float y, float w, float h,
                                        int c1, int c2,
                                        NanoVGHelper.GradientDirection direction) {
        if (w <= 0 || h <= 0) return;
        final float[] v = NanoVGHelper.GradientDirection.getValues(x, y, w, h, direction);
        NanoVGQueue.nvg(() -> {
            long vg = NanoVGQueue.vg();
            NanoVG.nvgBeginPath(vg);
            NanoVG.nvgRect(vg, x, y, w, h);
            org.lwjgl.nanovg.NVGColor a = allocColor(c1);
            org.lwjgl.nanovg.NVGColor b = allocColor(c2);
            org.lwjgl.nanovg.NVGPaint paint = linearPaint(vg, v[0], v[1], v[2], v[3], a, b);
            NanoVG.nvgFillPaint(vg, paint);
            NanoVG.nvgFill(vg);
            a.free();
            b.free();
            paint.free();
        });
    }

    /** 圆角渐变矩形（Direction 版）。 */
    public static void drawGradientRoundedRect(float x, float y, float w, float h,
                                               int c1, int c2, float radius,
                                               NanoVGHelper.GradientDirection direction) {
        if (w <= 0 || h <= 0) return;
        final float[] v = NanoVGHelper.GradientDirection.getValues(x, y, w, h, direction);
        NanoVGQueue.nvg(() -> {
            long vg = NanoVGQueue.vg();
            NanoVG.nvgBeginPath(vg);
            NanoVG.nvgRoundedRect(vg, x, y, w, h, Math.max(0f, radius));
            org.lwjgl.nanovg.NVGColor a = allocColor(c1);
            org.lwjgl.nanovg.NVGColor b = allocColor(c2);
            org.lwjgl.nanovg.NVGPaint paint = linearPaint(vg, v[0], v[1], v[2], v[3], a, b);
            NanoVG.nvgFillPaint(vg, paint);
            NanoVG.nvgFill(vg);
            a.free();
            b.free();
            paint.free();
        });
    }

    // ---------- HSB 色相框 ----------
    /** HSB 颜色选择框（色相 + 明度/饱和度）。 */
    public static void drawHSBBox(float x, float y, float w, float h, int colorTarget) {
        if (w <= 0 || h <= 0) return;
        NanoVGQueue.nvg(() -> NanoVGHelper.INSTANCE.drawHSBBox(
                NanoVGQueue.vg(), x, y, w, h, colorTarget));
    }

    // ---------- 椭圆 ----------
    /** 实心椭圆。 */
    public static void drawEllipse(float cx, float cy, float rx, float ry, int color) {
        if (rx <= 0f || ry <= 0f || (color >>> 24) == 0) return;
        NanoVGQueue.nvg(() -> {
            long vg = NanoVGQueue.vg();
            NanoVG.nvgBeginPath(vg);
            NanoVG.nvgEllipse(vg, cx, cy, rx, ry);
            nvgFill(vg, color);
            NanoVG.nvgFill(vg);
        });
    }

    /** 空心椭圆。 */
    public static void drawHollowEllipse(float cx, float cy, float rx, float ry,
                                         int color, float thickness) {
        if (rx <= 0f || ry <= 0f || thickness <= 0f) return;
        NanoVGQueue.nvg(() -> {
            long vg = NanoVGQueue.vg();
            NanoVG.nvgBeginPath(vg);
            NanoVG.nvgEllipse(vg, cx, cy, Math.max(0.1f, rx - thickness / 2f),
                    Math.max(0.1f, ry - thickness / 2f));
            nvgStroke(vg, color);
            NanoVG.nvgStrokeWidth(vg, thickness);
            NanoVG.nvgStroke(vg);
        });
    }

    // ---------- 原始文字（不处理 § 格式） ----------
    public static void drawRawText(String text, float x, float y, int color,
                                   float size, Font font) {
        if (text == null || text.isEmpty()) return;
        NanoVGQueue.nvg(() -> NanoVGHelper.INSTANCE.drawRawText(
                NanoVGQueue.vg(), text, x, y, color, size, font));
    }

    public static void drawRawTextWithFormatting(String text, float x, float y,
                                                 int color, float size, Font font) {
        if (text == null || text.isEmpty()) return;
        NanoVGQueue.nvg(() -> NanoVGHelper.INSTANCE.drawRawTextWithFormatting(
                NanoVGQueue.vg(), text, x, y, color, size, font));
    }

    // ---------- 换行文字 ----------
    /** 在指定宽度内自动换行绘制。lineHeight <= 0 用默认行高。 */
    public static void drawWrappedString(String text, float x, float y, float width,
                                         int color, float size, Font font) {
        drawWrappedString(text, x, y, width, color, size, 0f, font);
    }

    public static void drawWrappedString(String text, float x, float y, float width,
                                         int color, float size, float lineHeight, Font font) {
        if (text == null || text.isEmpty() || width <= 0f) return;
        final float lh = lineHeight > 0f ? lineHeight : getTextHeight(size, font);
        NanoVGQueue.nvg(() -> NanoVGHelper.INSTANCE.drawWrappedString(
                NanoVGQueue.vg(), text, x, y, width, color, size, lh, font));
    }

    // ---------- 换行测量 ----------
    public static float[] getWrappedStringBounds(String text, float width,
                                                 float size, Font font) {
        return NanoVGHelper.INSTANCE.getWrappedStringBounds(
                NanoVGQueue.vg(), text, width, size, font);
    }

    public static float[] getWrappedStringBounds(String text, float width, float size,
                                                 float lineHeight, Font font) {
        return NanoVGHelper.INSTANCE.getWrappedStringBounds(
                NanoVGQueue.vg(), text, width, size, lineHeight, font);
    }

    public static float getWrappedStringHeight(String text, float width,
                                               float size, float lineHeight, Font font) {
        if (text == null || text.isEmpty()) return 0f;
        return NanoVGHelper.INSTANCE.getWrappedStringHeight(
                NanoVGQueue.vg(), text, width, size, lineHeight, font);
    }

    public static float getWrappedStringWidth(String text, float width,
                                              float size, Font font) {
        if (text == null || text.isEmpty()) return 0f;
        return NanoVGHelper.INSTANCE.getWrappedStringWidth(
                NanoVGQueue.vg(), text, width, size, font);
    }

    public static float getWrappedStringWidth(String text, float width, float size,
                                              float lineHeight, Font font) {
        if (text == null || text.isEmpty()) return 0f;
        return NanoVGHelper.INSTANCE.getWrappedStringWidth(
                NanoVGQueue.vg(), text, width, size, lineHeight, font);
    }

    // ---------- Image / SVG 对象版 ----------
    public static void drawImage(dev.elysia.client.nvg.asset.Image image,
                                 float x, float y, float w, float h) {
        NanoVGQueue.nvg(() -> NanoVGHelper.INSTANCE.drawImage(
                NanoVGQueue.vg(), image, x, y, w, h));
    }

    public static void drawImage(dev.elysia.client.nvg.asset.Image image,
                                 float x, float y, float w, float h, int color) {
        NanoVGQueue.nvg(() -> NanoVGHelper.INSTANCE.drawImage(
                NanoVGQueue.vg(), image, x, y, w, h, color));
    }

    public static void drawRoundImage(dev.elysia.client.nvg.asset.Image image,
                                      float x, float y, float w, float h, float radius) {
        NanoVGQueue.nvg(() -> NanoVGHelper.INSTANCE.drawRoundImage(
                NanoVGQueue.vg(), image, x, y, w, h, radius));
    }

    public static void drawSvg(dev.elysia.client.nvg.asset.SVG svg,
                               float x, float y, float w, float h) {
        NanoVGQueue.nvg(() -> NanoVGHelper.INSTANCE.drawSvg(
                NanoVGQueue.vg(), svg, x, y, w, h, Math.max(1f, getGuiScale())));
    }

    public static void drawSvg(dev.elysia.client.nvg.asset.SVG svg,
                               float x, float y, float w, float h, int color) {
        NanoVGQueue.nvg(() -> NanoVGHelper.INSTANCE.drawSvg(
                NanoVGQueue.vg(), svg, x, y, w, h, color, Math.max(1f, getGuiScale())));
    }

    public static void drawSvg(dev.elysia.client.nvg.asset.SVG svg,
                               float x, float y, float w, float h, int color, float scale) {
        NanoVGQueue.nvg(() -> NanoVGHelper.INSTANCE.drawSvg(
                NanoVGQueue.vg(), svg, x, y, w, h, color, scale));
    }

    // ---------- Info 圆形图标 ----------
    public static void drawInfo(dev.elysia.client.nvg.config.InfoType type,
                                float x, float y, float size) {
        NanoVGQueue.nvg(() -> NanoVGHelper.INSTANCE.drawInfo(
                NanoVGQueue.vg(), type, x, y, size));
    }

    // ---------- 变换 ----------
    public static void scale(float x, float y) {
        NanoVGQueue.nvg(() -> NanoVGHelper.INSTANCE.scale(NanoVGQueue.vg(), x, y));
    }

    public static void translate(float x, float y) {
        NanoVGQueue.nvg(() -> NanoVGHelper.INSTANCE.translate(NanoVGQueue.vg(), x, y));
    }

    public static void rotate(double angle) {
        NanoVGQueue.nvg(() -> NanoVGHelper.INSTANCE.rotate(NanoVGQueue.vg(), angle));
    }

    public static void resetTransform() {
        NanoVGQueue.nvg(() -> NanoVGHelper.INSTANCE.resetTransform(NanoVGQueue.vg()));
    }

    // ---------- 全局 alpha ----------
    public static void setGlobalAlpha(float alpha) {
        NanoVGQueue.nvg(() -> NanoVGHelper.INSTANCE.setAlpha(NanoVGQueue.vg(), alpha));
    }

    // ---------- NVGColor 工具 ----------
    public static org.lwjgl.nanovg.NVGColor nvgColor(int argb) {
        return NanoVGHelper.INSTANCE.color(NanoVGQueue.vg(), argb);
    }

    public static void fillNVGColorWithRGBA(float r, float g, float b, float a,
                                            org.lwjgl.nanovg.NVGColor out) {
        NanoVGHelper.INSTANCE.fillNVGColorWithRGBA(r, g, b, a, out);
    }

    // ---------- 状态 / 像素 ----------
    public static boolean isDrawing() {
        return NanoVGHelper.INSTANCE.isDrawing();
    }

    public static int[] readPixels(int x, int y, int w, int h) {
        return NanoVGHelper.INSTANCE.readPixels(x, y, w, h);
    }


    /**
     * 把世界坐标投影成屏幕逻辑像素坐标（NanoVG 的 GUI 坐标系，0,0 左上）。
     * 返回 null 表示在相机背后或不可见。
     */
    public static Vec3 project(final float factor, final double x, final double y, final double z) {
        // 自己分配缓冲，别依赖 ActiveRenderInfo 的 private 字段
        java.nio.FloatBuffer out = BufferUtils.createFloatBuffer(3);
        // 1.8.8 里 Project.gluProject 的 float 重载：
        // boolean gluProject(float objX, float objY, float objZ,
        //                    FloatBuffer modelMatrix, FloatBuffer projMatrix,
        //                    IntBuffer viewport, FloatBuffer winPos)
        if (org.lwjgl.util.glu.Project.gluProject(
                (float) x, (float) y, (float) z,
                ActiveRenderInfo.MODELVIEW,
                ActiveRenderInfo.PROJECTION,
                ActiveRenderInfo.VIEWPORT,
                out)) {
            float sx = out.get(0);
            float sy = out.get(1);
            float sz = out.get(2);
            return new Vec3(
                    sx / factor,
                    (Display.getHeight() - sy) / factor,
                    sz);
        }
        return null;
    }

    /** 屏幕坐标。替代 com.sun.javafx.geom.Vec2f：Java 21 模块系统不导出 com.sun.javafx.geom，外部启动器会直接 IllegalAccessError。 */
    public static final class ScreenPos {
        public final float x;
        public final float y;

        public ScreenPos(float x, float y) {
            this.x = x;
            this.y = y;
        }
    }

    public static ScreenPos entityScreenPos(Entity entity, float partialTicks) {
        if (entity == null || mc == null || mc.thePlayer == null) return null;

        double x = entity.lastTickPosX + (entity.posX - entity.lastTickPosX) * partialTicks
                - mc.getRenderManager().viewerPosX;
        double y = entity.lastTickPosY + (entity.posY - entity.lastTickPosY) * partialTicks
                - mc.getRenderManager().viewerPosY + entity.height / 2.0;
        double z = entity.lastTickPosZ + (entity.posZ - entity.lastTickPosZ) * partialTicks
                - mc.getRenderManager().viewerPosZ;

        float factor = getGuiScale();
        Vec3 projected = project(factor, x, y, z);
        if (projected == null) return null;
        // NDC z 范围是 -1..1
        if (projected.zCoord < -1 || projected.zCoord > 1) return null;
        return new ScreenPos((float) projected.xCoord, (float) projected.yCoord);
    }

    // add blurs
    // ============================================================
    //  带模糊的矩形绘制（WithBlur）
    // ============================================================

    /**
     * 带模糊的普通矩形。
     * @param blurRadius 模糊半径（只用于 BlurRenderer 的圆角，传 0 表示直角）
     */
    public static void drawRectWithBlur(float x, float y, float w, float h, int color, float blurRadius) {
        if (w <= 0 || h <= 0) return;
        if (BlurRenderer.isAvailable()) {
            NanoVGQueue.gl(() -> BlurRenderer.render(x, y, w, h, blurRadius));
        }
        drawRect(x, y, w, h, color);
    }

    /** 带模糊的圆角矩形描边：先糊，再画 outline。 */
    public static void drawRoundedOutlineWithBlur(float x, float y, float w, float h,
                                                  float radius, float thickness,
                                                  int fillColor, int outlineColor) {
        if (w <= 0 || h <= 0) return;
        if (BlurRenderer.isAvailable()) {
            NanoVGQueue.gl(() -> BlurRenderer.render(x, y, w, h, radius));
        }
        drawRoundedOutline(x, y, w, h, radius, thickness, fillColor, outlineColor);
    }

    /**
     * 带模糊的变角圆角矩形。
     * BlurRenderer 只支持单一 radius，这里取四角最小值作为模糊圆角；
     * 四角全 0 时按直角模糊（radius=0）。
     */
    public static void drawRoundedRectVariedWithBlur(float x, float y, float w, float h,
                                                     int color,
                                                     float rTL, float rTR, float rBR, float rBL) {
        if (w <= 0 || h <= 0) return;
        if (BlurRenderer.isAvailable()) {
            float r = Math.min(Math.min(rTL, rTR), Math.min(rBR, rBL));
            float finalR = Math.max(0f, r);
            NanoVGQueue.gl(() -> BlurRenderer.render(x, y, w, h, finalR));
        }
        drawRoundedRectVaried(x, y, w, h, color, rTL, rTR, rBR, rBL);
    }

    /** 带模糊的渐变矩形（四角）。 */
    public static void drawGradientRectWithBlur(float x, float y, float w, float h,
                                                int c1, int c2, int c3, int c4, float blurRadius) {
        if (w <= 0 || h <= 0) return;
        if (BlurRenderer.isAvailable()) {
            NanoVGQueue.gl(() -> BlurRenderer.render(x, y, w, h, blurRadius));
        }
        drawGradientRect(x, y, w, h, c1, c2, c3, c4);
    }

    /** 带模糊的水平渐变矩形。 */
    public static void drawHorizontalGradientWithBlur(float x, float y, float w, float h,
                                                      int c1, int c2, float blurRadius) {
        if (w <= 0 || h <= 0) return;
        if (BlurRenderer.isAvailable()) {
            NanoVGQueue.gl(() -> BlurRenderer.render(x, y, w, h, blurRadius));
        }
        drawHorizontalGradient(x, y, w, h, c1, c2);
    }

    /** 带模糊的垂直渐变矩形。 */
    public static void drawVerticalGradientWithBlur(float x, float y, float w, float h,
                                                    int c1, int c2, float blurRadius) {
        if (w <= 0 || h <= 0) return;
        if (BlurRenderer.isAvailable()) {
            NanoVGQueue.gl(() -> BlurRenderer.render(x, y, w, h, blurRadius));
        }
        drawVerticalGradient(x, y, w, h, c1, c2);
    }

    /** 带模糊的边框矩形（只糊内部区域，不画模糊边框）。 */
    public static void drawBorderedRectWithBlur(float x, float y, float w, float h,
                                                float thickness, int fill, int border,
                                                float blurRadius) {
        if (w <= 0 || h <= 0) return;
        if (BlurRenderer.isAvailable()) {
            NanoVGQueue.gl(() -> BlurRenderer.render(x + thickness, y + thickness,
                    Math.max(0f, w - thickness * 2), Math.max(0f, h - thickness * 2), blurRadius));
        }
        drawBorderedRect(x, y, w, h, thickness, fill, border);
    }

    /** 带模糊的 Direction 版渐变矩形。 */
    public static void drawGradientRectWithBlur(float x, float y, float w, float h,
                                                int c1, int c2,
                                                NanoVGHelper.GradientDirection direction,
                                                float blurRadius) {
        if (w <= 0 || h <= 0) return;
        if (BlurRenderer.isAvailable()) {
            NanoVGQueue.gl(() -> BlurRenderer.render(x, y, w, h, blurRadius));
        }
        drawGradientRect(x, y, w, h, c1, c2, direction);
    }

    /** 带模糊的圆角渐变矩形。 */
    public static void drawGradientRoundedRectWithBlur(float x, float y, float w, float h,
                                                       int c1, int c2, float radius,
                                                       NanoVGHelper.GradientDirection direction) {
        if (w <= 0 || h <= 0) return;
        if (BlurRenderer.isAvailable()) {
            NanoVGQueue.gl(() -> BlurRenderer.render(x, y, w, h, radius));
        }
        drawGradientRoundedRect(x, y, w, h, c1, c2, radius, direction);
    }

    // Entity 3D
    public static void drawEntity(final Entity entity, final Color color) {
        final AxisAlignedBB axisAlignedBB = getEntityAABB(entity);
        drawAxisAlignedBB(
                new AxisAlignedBB(axisAlignedBB.minX, axisAlignedBB.minY, axisAlignedBB.minZ, axisAlignedBB.maxX, axisAlignedBB.maxY + 0.1, axisAlignedBB.maxZ),
                color
        );
    }

    private static AxisAlignedBB getEntityAABB(Entity entity) {
        final RenderManager renderManager = mc.getRenderManager();
        final Timer timer = mc.getTimer();

        final double x = entity.lastTickPosX + (entity.posX - entity.lastTickPosX) * timer.renderPartialTicks
                - renderManager.getRenderPosX();
        final double y = entity.lastTickPosY + (entity.posY - entity.lastTickPosY) * timer.renderPartialTicks
                - renderManager.getRenderPosY();
        final double z = entity.lastTickPosZ + (entity.posZ - entity.lastTickPosZ) * timer.renderPartialTicks
                - renderManager.getRenderPosZ();

        return entity.getEntityBoundingBox()
                .offset(-entity.posX, -entity.posY, -entity.posZ)
                .offset(x, y, z);
    }

    public static void drawAxisAlignedBB(final AxisAlignedBB axisAlignedBB, final Color color) {
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glEnable(GL_BLEND);
        glLineWidth(2F);
        glDisable(GL_TEXTURE_2D);
        glDisable(GL_DEPTH_TEST);
        glDepthMask(false);
        glColor(color);
        drawFilledBox(axisAlignedBB);
        glColor4f(1.0f, 1.0f, 1.0f, 1.0f);
        glEnable(GL_TEXTURE_2D);
        glEnable(GL_DEPTH_TEST);
        glDepthMask(true);
        glDisable(GL_BLEND);
    }

    public static void drawFilledBox(final AxisAlignedBB bb) {
        final Tessellator tessellator = Tessellator.getInstance();
        final WorldRenderer wr = tessellator.getWorldRenderer();   // 1.8.8: getWorldRenderer()

        wr.begin(7, DefaultVertexFormats.POSITION);               // GL_QUADS = 7

        wr.pos(bb.minX, bb.minY, bb.minZ).endVertex();
        wr.pos(bb.minX, bb.maxY, bb.minZ).endVertex();
        wr.pos(bb.maxX, bb.minY, bb.minZ).endVertex();
        wr.pos(bb.maxX, bb.maxY, bb.minZ).endVertex();
        wr.pos(bb.maxX, bb.minY, bb.maxZ).endVertex();
        wr.pos(bb.maxX, bb.maxY, bb.maxZ).endVertex();
        wr.pos(bb.minX, bb.minY, bb.maxZ).endVertex();
        wr.pos(bb.minX, bb.maxY, bb.maxZ).endVertex();

        wr.pos(bb.maxX, bb.maxY, bb.minZ).endVertex();
        wr.pos(bb.maxX, bb.minY, bb.minZ).endVertex();
        wr.pos(bb.minX, bb.maxY, bb.minZ).endVertex();
        wr.pos(bb.minX, bb.minY, bb.minZ).endVertex();
        wr.pos(bb.minX, bb.maxY, bb.maxZ).endVertex();
        wr.pos(bb.minX, bb.minY, bb.maxZ).endVertex();
        wr.pos(bb.maxX, bb.maxY, bb.maxZ).endVertex();
        wr.pos(bb.maxX, bb.minY, bb.maxZ).endVertex();

        wr.pos(bb.minX, bb.maxY, bb.minZ).endVertex();
        wr.pos(bb.maxX, bb.maxY, bb.minZ).endVertex();
        wr.pos(bb.maxX, bb.maxY, bb.maxZ).endVertex();
        wr.pos(bb.minX, bb.maxY, bb.maxZ).endVertex();
        wr.pos(bb.minX, bb.maxY, bb.minZ).endVertex();
        wr.pos(bb.minX, bb.maxY, bb.maxZ).endVertex();
        wr.pos(bb.maxX, bb.maxY, bb.maxZ).endVertex();
        wr.pos(bb.maxX, bb.maxY, bb.minZ).endVertex();

        wr.pos(bb.minX, bb.minY, bb.minZ).endVertex();
        wr.pos(bb.maxX, bb.minY, bb.minZ).endVertex();
        wr.pos(bb.maxX, bb.minY, bb.maxZ).endVertex();
        wr.pos(bb.minX, bb.minY, bb.maxZ).endVertex();
        wr.pos(bb.minX, bb.minY, bb.minZ).endVertex();
        wr.pos(bb.minX, bb.minY, bb.maxZ).endVertex();
        wr.pos(bb.maxX, bb.minY, bb.maxZ).endVertex();
        wr.pos(bb.maxX, bb.minY, bb.minZ).endVertex();

        wr.pos(bb.minX, bb.minY, bb.minZ).endVertex();
        wr.pos(bb.minX, bb.maxY, bb.minZ).endVertex();
        wr.pos(bb.minX, bb.minY, bb.maxZ).endVertex();
        wr.pos(bb.minX, bb.maxY, bb.maxZ).endVertex();
        wr.pos(bb.maxX, bb.minY, bb.maxZ).endVertex();
        wr.pos(bb.maxX, bb.maxY, bb.maxZ).endVertex();
        wr.pos(bb.maxX, bb.minY, bb.minZ).endVertex();
        wr.pos(bb.maxX, bb.maxY, bb.minZ).endVertex();

        wr.pos(bb.minX, bb.maxY, bb.maxZ).endVertex();
        wr.pos(bb.minX, bb.minY, bb.maxZ).endVertex();
        wr.pos(bb.minX, bb.maxY, bb.minZ).endVertex();
        wr.pos(bb.minX, bb.minY, bb.minZ).endVertex();
        wr.pos(bb.maxX, bb.maxY, bb.minZ).endVertex();
        wr.pos(bb.maxX, bb.minY, bb.minZ).endVertex();
        wr.pos(bb.maxX, bb.maxY, bb.maxZ).endVertex();
        wr.pos(bb.maxX, bb.minY, bb.maxZ).endVertex();

        tessellator.draw();
    }

    public static void glColor(final int red, final int green, final int blue, final int alpha) {
        GL11.glColor4f(red / 255F, green / 255F, blue / 255F, alpha / 255F);
    }

    public static void glColor(final Color color) {
        glColor(color.getRed(), color.getGreen(), color.getBlue(), color.getAlpha());
    }

    private static void glColor(final int hex) {
        glColor(hex >> 16 & 0xFF, hex >> 8 & 0xFF, hex & 0xFF, hex >> 24 & 0xFF);
    }

    /** 当前逻辑屏幕宽（ScaledResolution.getScaledWidth）。 */
    public static float getScaledWidth() {
        if (mc == null || mc.displayWidth <= 0 || mc.displayHeight <= 0) return 1920f;
        return sr().getScaledWidth();
    }

    /** 当前逻辑屏幕高（ScaledResolution.getScaledHeight）。 */
    public static float getScaledHeight() {
        if (mc == null || mc.displayWidth <= 0 || mc.displayHeight <= 0) return 1080f;
        return sr().getScaledHeight();
    }
}
