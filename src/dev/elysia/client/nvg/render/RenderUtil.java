package dev.elysia.client.nvg.render;

import dev.elysia.client.nvg.NanoVGHelper;
import dev.elysia.client.nvg.font.Font;
import dev.elysia.client.nvg.font.Fonts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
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
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;

import java.awt.Color;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static org.lwjgl.opengl.GL11.*;

/**
 * 统一渲染入口 —— GL 版（手机 / GLES 兼容，彻底剥离 NanoVG）。
 *
 * <p>移植自原 NanoVG 版 RenderUtil，<b>公共方法签名保持不变</b>，全部改用原版
 * GL11 + {@link Tessellator} + {@code fontRendererObj} 绘制：
 * <ul>
 *   <li>矩形 / 渐变 / 圆角 / 圆 / 椭圆 / 三角 / 线段 → Tessellator 顶点色图元；</li>
 *   <li>文字 → 原版 {@code Minecraft.fontRendererObj}（带 § 格式支持，按 size 缩放）；</li>
 *   <li>模糊（Blur）→ 不再可用，自动回退为纯色底；</li>
 *   <li>SVG → 无法光栅化，空操作。</li>
 * </ul>
 *
 * <p>坐标系与原来一致：(0,0) 左上、逻辑像素、ARGB 颜色。
 * 坐标变换（原 NanoVG 的 translate/scale）改为 {@link #pushScale}/{@link #popScale}
 * 维护的变换栈，HUD 缩放与 ClickGui 打开动画都用它。
 */
public final class RenderUtil {

    private static final Minecraft mc = Minecraft.getMinecraft();

    // ============================================================
    //  字体（保留常量：大量调用方仍把 Fonts.* 作为参数传入）
    // ============================================================

    public static final Font FONT_REGULAR = Fonts.SPACE_GROTESK_MEDIUM;
    public static final Font FONT_SEMIBOLD = Fonts.SPACE_GROTESK_BOLD;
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
    //  变换栈 / 全局 alpha
    // ============================================================

    private static final class Transform {
        float sx = 1f, sy = 1f, tx = 0f, ty = 0f;
    }

    private static final Deque<Transform> TRANSFORM_STACK = new ArrayDeque<Transform>();

    static {
        TRANSFORM_STACK.push(new Transform());
    }

    private static Transform cur() {
        Transform t = TRANSFORM_STACK.peek();
        return t == null ? new Transform() : t;
    }

    private static float mx(float x) {
        return x * cur().sx + cur().tx;
    }

    private static float my(float y) {
        return y * cur().sy + cur().ty;
    }

    private static float mw(float w) {
        return w * cur().sx;
    }

    private static float mh(float h) {
        return h * cur().sy;
    }

    /**
     * 以 (pivotX, pivotY) 为轴心做等比缩放：等价于原来的
     * {@code nvgTranslate(pivot); nvgScale(s); nvgTranslate(-pivot)}。
     * 必须与 {@link #popScale()} 成对调用（HUD 的 Scale、ClickGui 的打开动画）。
     */
    public static void pushScale(float pivotX, float pivotY, float scale) {
        pushScale(pivotX, pivotY, scale, scale);
    }

    public static void pushScale(float pivotX, float pivotY, float scaleX, float scaleY) {
        Transform p = cur();
        Transform n = new Transform();
        n.sx = p.sx * scaleX;
        n.sy = p.sy * scaleY;
        n.tx = p.tx + p.sx * (pivotX * (1f - scaleX));
        n.ty = p.ty + p.sy * (pivotY * (1f - scaleY));
        TRANSFORM_STACK.push(n);
    }

    /** 弹出最近一次 {@link #pushScale}。 */
    public static void popScale() {
        if (TRANSFORM_STACK.size() > 1) {
            TRANSFORM_STACK.pop();
        }
    }

    /** 清空变换栈。 */
    public static void resetTransform() {
        TRANSFORM_STACK.clear();
        TRANSFORM_STACK.push(new Transform());
    }

    private static float globalAlpha = 1f;

    /** 设置全局 alpha 乘数（0~1），对所有绘制生效；用完请恢复成 1。 */
    public static void setGlobalAlpha(float alpha) {
        globalAlpha = Math.max(0f, Math.min(1f, alpha));
    }

    /** 乘上全局 alpha。 */
    private static int ga(int color) {
        if (globalAlpha >= 0.999f) return color;
        int a = (int) (((color >>> 24) & 0xFF) * globalAlpha);
        return (a << 24) | (color & 0xFFFFFF);
    }

    private static FontRenderer fr() {
        if (mc == null) return null;
        return mc.fontRendererObj;
    }

    // ============================================================
    //  底层 GL 图元
    // ============================================================

    private static void beginColorDraw() {
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                GL11.GL_ONE, GL11.GL_ZERO);
        GlStateManager.disableTexture2D();
        GlStateManager.enableAlpha();
        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    private static void endColorDraw() {
        GlStateManager.enableTexture2D();
        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    /** 画一个纯色/四角色 quad（坐标已变换、颜色已乘全局 alpha）。 */
    private static void quad(final float x1, final float y1, final float x2, final float y2,
                             final int cTL, final int cBL, final int cBR, final int cTR) {
        if (x2 <= x1 || y2 <= y1) return;
        beginColorDraw();
        Tessellator tess = Tessellator.getInstance();
        WorldRenderer wr = tess.getWorldRenderer();
        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);

        wr.pos(x1, y2, 0.0D).color((cBL >> 16 & 0xFF) / 255f, (cBL >> 8 & 0xFF) / 255f,
                (cBL & 0xFF) / 255f, (cBL >>> 24 & 0xFF) / 255f).endVertex();
        wr.pos(x2, y2, 0.0D).color((cBR >> 16 & 0xFF) / 255f, (cBR >> 8 & 0xFF) / 255f,
                (cBR & 0xFF) / 255f, (cBR >>> 24 & 0xFF) / 255f).endVertex();
        wr.pos(x2, y1, 0.0D).color((cTR >> 16 & 0xFF) / 255f, (cTR >> 8 & 0xFF) / 255f,
                (cTR & 0xFF) / 255f, (cTR >>> 24 & 0xFF) / 255f).endVertex();
        wr.pos(x1, y1, 0.0D).color((cTL >> 16 & 0xFF) / 255f, (cTL >> 8 & 0xFF) / 255f,
                (cTL & 0xFF) / 255f, (cTL >>> 24 & 0xFF) / 255f).endVertex();

        tess.draw();
        endColorDraw();
    }

    private static void vertex(WorldRenderer wr, float x, float y, int color) {
        wr.pos(x, y, 0.0D).color((color >> 16 & 0xFF) / 255f, (color >> 8 & 0xFF) / 255f,
                (color & 0xFF) / 255f, (color >>> 24 & 0xFF) / 255f).endVertex();
    }

    /** 圆角路径的一段圆弧，顺时针追加进 wr（屏幕坐标系 y 向下）。 */
    private static void appendArc(WorldRenderer wr, float cx, float cy, float rx, float ry,
                                  float startDeg, float endDeg, int color) {
        int seg = 6;
        for (int i = 0; i <= seg; i++) {
            float ang = (float) Math.toRadians(startDeg + (endDeg - startDeg) * i / (float) seg);
            vertex(wr, cx + rx * (float) Math.cos(ang), cy + ry * (float) Math.sin(ang), color);
        }
    }

    /**
     * 按四角半径画圆角矩形（用三角形扇填充）。坐标已变换。
     * 半径 <= 0.01 的角按直角处理。
     */
    private static void fillRounded(final float x0, final float y0, final float x1, final float y1,
                                    float rTL, float rTR, float rBR, float rBL, final int color) {
        if (x1 <= x0 || y1 <= y0) return;
        float w = x1 - x0;
        float h = y1 - y0;
        float maxR = Math.min(w, h) / 2f;
        rTL = clampR(rTL, maxR);
        rTR = clampR(rTR, maxR);
        rBR = clampR(rBR, maxR);
        rBL = clampR(rBL, maxR);

        if (rTL <= 0.01f && rTR <= 0.01f && rBR <= 0.01f && rBL <= 0.01f) {
            quad(x0, y0, x1, y1, color, color, color, color);
            return;
        }

        beginColorDraw();
        Tessellator tess = Tessellator.getInstance();
        WorldRenderer wr = tess.getWorldRenderer();
        wr.begin(GL11.GL_TRIANGLE_FAN, DefaultVertexFormats.POSITION_COLOR);
        vertex(wr, (x0 + x1) / 2f, (y0 + y1) / 2f, color);

        // 顺时针：左上角弧 → 右上角弧 → 右下角弧 → 左下角弧
        appendArc(wr, x0 + rTL, y0 + rTL, rTL, rTL, 180f, 270f, color);
        appendArc(wr, x1 - rTR, y0 + rTR, rTR, rTR, 270f, 360f, color);
        appendArc(wr, x1 - rBR, y1 - rBR, rBR, rBR, 0f, 90f, color);
        appendArc(wr, x0 + rBL, y1 - rBL, rBL, rBL, 90f, 180f, color);

        tess.draw();
        endColorDraw();
    }

    private static void fillRounded(float x, float y, float w, float h, float radius, int color) {
        fillRounded(x, y, x + w, y + h, radius, radius, radius, radius, color);
    }

    /** 圆角路径描边（GL_LINE_LOOP + glLineWidth）。坐标已变换。 */
    private static void strokeRounded(final float x0, final float y0, final float x1, final float y1,
                                      float rTL, float rTR, float rBR, float rBL,
                                      final int color, float thickness) {
        if (x1 <= x0 || y1 <= y0) return;
        float w = x1 - x0;
        float h = y1 - y0;
        float maxR = Math.min(w, h) / 2f;
        rTL = clampR(rTL, maxR);
        rTR = clampR(rTR, maxR);
        rBR = clampR(rBR, maxR);
        rBL = clampR(rBL, maxR);

        beginColorDraw();
        GL11.glLineWidth(Math.max(1f, thickness));
        Tessellator tess = Tessellator.getInstance();
        WorldRenderer wr = tess.getWorldRenderer();
        wr.begin(GL11.GL_LINE_LOOP, DefaultVertexFormats.POSITION_COLOR);

        appendArc(wr, x0 + rTL, y0 + rTL, rTL, rTL, 180f, 270f, color);
        appendArc(wr, x1 - rTR, y0 + rTR, rTR, rTR, 270f, 360f, color);
        appendArc(wr, x1 - rBR, y1 - rBR, rBR, rBR, 0f, 90f, color);
        appendArc(wr, x0 + rBL, y1 - rBL, rBL, rBL, 90f, 180f, color);

        tess.draw();
        GL11.glLineWidth(1f);
        endColorDraw();
    }

    private static void strokeRounded(float x, float y, float w, float h, float radius,
                                      int color, float thickness) {
        strokeRounded(x, y, x + w, y + h, radius, radius, radius, radius, color, thickness);
    }

    private static float clampR(float r, float max) {
        if (r <= 0f) return 0f;
        return Math.min(r, Math.max(0f, max));
    }

    // ============================================================
    //  基础矩形
    // ============================================================

    /** 填充矩形。ARGB 颜色。 */
    public static void drawRect(float x, float y, float w, float h, int color) {
        if (w <= 0 || h <= 0 || (color >>> 24) == 0) return;
        int c = ga(color);
        quad(mx(x), my(y), mx(x + w), my(y + h), c, c, c, c);
    }

    public static void drawRect(double x, double y, double w, double h, int color) {
        drawRect((float) x, (float) y, (float) w, (float) h, color);
    }

    /** 带 alpha 缩放的矩形 */
    public static void drawRect(float x, float y, float w, float h, int color, float alphaMul) {
        drawRect(x, y, w, h, withAlpha(color, alphaMul));
    }

    // ============================================================
    //  圆角矩形 —— Tenacity 风格 SDF 着色器（RoundedUtil 移植）
    // ============================================================

    /*
     * 原三角形扇（GL_TRIANGLE_FAN）拼圆角在手机端会炸，这里换成 Tenacity 的做法：
     * 画一个和控件等大的 quad，片元着色器里用圆角矩形 SDF 算覆盖率（带 1px 抗锯齿）。
     * 位置/尺寸统一换算成帧缓冲像素（逻辑坐标 * GUI Scale，y 轴翻转），
     * 与 gl_FragCoord 对齐；所有变换（pushScale / globalAlpha）仍然生效。
     */

    /** 圆角矩形填充：uniform location(x,y 左下角像素), rectSize, color, radii(TL,TR,BR,BL 像素)。 */
    private static final String FRAG_ROUNDED =
            "#version 120\n" +
            "uniform vec2 location;\n" +
            "uniform vec2 rectSize;\n" +
            "uniform vec4 color;\n" +
            "uniform vec4 radii;\n" +
            "void main() {\n" +
            "    vec2 halfSize = rectSize * 0.5;\n" +
            "    vec2 p = gl_FragCoord.xy - location - halfSize;\n" +
            "    float r = (p.y > 0.0)\n" +
            "        ? ((p.x > 0.0) ? radii.y : radii.x)\n" +
            "        : ((p.x > 0.0) ? radii.z : radii.w);\n" +
            "    r = clamp(r, 0.0, min(halfSize.x, halfSize.y));\n" +
            "    vec2 q = abs(p) - halfSize + r;\n" +
            "    float dist = length(max(q, vec2(0.0, 0.0))) + min(max(q.x, q.y), 0.0) - r;\n" +
            "    float alpha = 1.0 - smoothstep(-0.5, 0.5, dist);\n" +
            "    gl_FragColor = vec4(color.rgb, color.a * alpha);\n" +
            "}\n";

    /** 圆角矩形描边（贴在内侧的一圈）：uniform location, rectSize, color, radius, thickness。 */
    private static final String FRAG_ROUNDED_OUTLINE =
            "#version 120\n" +
            "uniform vec2 location;\n" +
            "uniform vec2 rectSize;\n" +
            "uniform vec4 color;\n" +
            "uniform float radius;\n" +
            "uniform float thickness;\n" +
            "void main() {\n" +
            "    vec2 halfSize = rectSize * 0.5;\n" +
            "    vec2 p = gl_FragCoord.xy - location - halfSize;\n" +
            "    float r = clamp(radius, 0.0, min(halfSize.x, halfSize.y));\n" +
            "    vec2 q = abs(p) - halfSize + r;\n" +
            "    float dist = length(max(q, vec2(0.0, 0.0))) + min(max(q.x, q.y), 0.0) - r;\n" +
            "    float outer = 1.0 - smoothstep(-0.5, 0.5, dist);\n" +
            "    float inner = 1.0 - smoothstep(-thickness - 0.5, -thickness + 0.5, dist);\n" +
            "    float alpha = clamp(outer - inner, 0.0, 1.0) * color.a;\n" +
            "    gl_FragColor = vec4(color.rgb, alpha);\n" +
            "}\n";

    /** 圆角矩形四角渐变（Tenacity roundedRectGradient 的 gl_FragCoord 版，带抖动防色带）。 */
    private static final String FRAG_ROUNDED_GRADIENT =
            "#version 120\n" +
            "uniform vec2 location;\n" +
            "uniform vec2 rectSize;\n" +
            "uniform vec4 color1;\n" +
            "uniform vec4 color2;\n" +
            "uniform vec4 color3;\n" +
            "uniform vec4 color4;\n" +
            "uniform vec4 radii;\n" +
            "void main() {\n" +
            "    vec2 st = (gl_FragCoord.xy - location) / rectSize;\n" +
            "    vec2 halfSize = rectSize * 0.5;\n" +
            "    vec2 p = gl_FragCoord.xy - location - halfSize;\n" +
            "    float r = (p.y > 0.0)\n" +
            "        ? ((p.x > 0.0) ? radii.y : radii.x)\n" +
            "        : ((p.x > 0.0) ? radii.z : radii.w);\n" +
            "    r = clamp(r, 0.0, min(halfSize.x, halfSize.y));\n" +
            "    vec2 q = abs(p) - halfSize + r;\n" +
            "    float dist = length(max(q, vec2(0.0, 0.0))) + min(max(q.x, q.y), 0.0) - r;\n" +
            "    float alpha = 1.0 - smoothstep(-0.5, 0.5, dist);\n" +
            "    vec4 col = mix(mix(color1, color2, st.y), mix(color3, color4, st.y), st.x);\n" +
            "    col.rgb += mix(0.5 / 255.0, -0.5 / 255.0, fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453));\n" +
            "    col.rgb = max(col.rgb, vec3(0.0, 0.0, 0.0));\n" +
            "    gl_FragColor = vec4(col.rgb, col.a * alpha);\n" +
            "}\n";

    private static ShaderUtil SH_ROUNDED;
    private static ShaderUtil SH_ROUNDED_OUTLINE;
    private static ShaderUtil SH_ROUNDED_GRADIENT;
    private static boolean roundedShadersTried = false;

    private static void initRoundedShaders() {
        if (roundedShadersTried) return;
        roundedShadersTried = true;
        SH_ROUNDED = ShaderUtil.create("roundedRect", FRAG_ROUNDED);
        SH_ROUNDED_OUTLINE = ShaderUtil.create("roundRectOutline", FRAG_ROUNDED_OUTLINE);
        SH_ROUNDED_GRADIENT = ShaderUtil.create("roundedRectGradient", FRAG_ROUNDED_GRADIENT);
    }

    /** 三个圆角着色器是否都可用（不可用时退化到普通直角矩形）。 */
    private static boolean roundedShadersReady() {
        initRoundedShaders();
        return SH_ROUNDED != null && SH_ROUNDED.isValid()
                && SH_ROUNDED_OUTLINE != null && SH_ROUNDED_OUTLINE.isValid()
                && SH_ROUNDED_GRADIENT != null && SH_ROUNDED_GRADIENT.isValid();
    }

    private static float cr(int color) {
        return ((color >> 16) & 0xFF) / 255f;
    }

    private static float cg(int color) {
        return ((color >> 8) & 0xFF) / 255f;
    }

    private static float cb(int color) {
        return (color & 0xFF) / 255f;
    }

    private static float ca(int color) {
        return ((color >>> 24) & 0xFF) / 255f;
    }

    /** 用当前着色器画一个屏幕空间的 quad（坐标为逻辑像素，已经过 mx/my 变换）。
     *
     * <p>不再用 GL11.glBegin 立即模式：立即模式会和 Tessellator 的客户端顶点数组状态打架，
     * 在 GLES/GL4ES 上会让紧随其后的原版血条贴图错乱。这里统一走 Tessellator 的
     * POSITION 顶点流，着色器全部基于 gl_FragCoord，不需要 texcoord。 */
    private static void drawShaderQuad(float x0, float y0, float x1, float y1) {
        Tessellator tess = Tessellator.getInstance();
        WorldRenderer wr = tess.getWorldRenderer();
        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION);
        wr.pos(x0, y0, 0.0D).endVertex();
        wr.pos(x0, y1, 0.0D).endVertex();
        wr.pos(x1, y1, 0.0D).endVertex();
        wr.pos(x1, y0, 0.0D).endVertex();
        tess.draw();
    }

    /** 逻辑像素 → 帧缓冲像素的横向比例（比 scaleFactor 更准，分辨率不整除时无漂移）。 */
    private static float pxScale() {
        ScaledResolution r = sr();
        int sw = r.getScaledWidth();
        return sw <= 0 ? 1f : mc.displayWidth / (float) sw;
    }

    /** 逻辑像素 → 帧缓冲像素的纵向比例。 */
    private static float pyScale() {
        ScaledResolution r = sr();
        int sh = r.getScaledHeight();
        return sh <= 0 ? 1f : mc.displayHeight / (float) sh;
    }

    /** 把逻辑坐标（已变换）换算成着色器用的帧缓冲像素参数。 */
    private static void setRectUniforms(ShaderUtil sh, float px, float py, float pw, float ph) {
        float sx = pxScale();
        float sy = pyScale();
        // gl_FragCoord 原点在左下角：逻辑坐标 y 向下 → 帧缓冲 y 向上
        sh.setUniform2f("location", px * sx, mc.displayHeight - (py + ph) * sy);
        sh.setUniform2f("rectSize", pw * sx, ph * sy);
    }

    /** 圆角矩形填充（SDF 着色器版）。 */
    private static void drawRoundedShader(float x, float y, float w, float h,
                                          float rTL, float rTR, float rBR, float rBL, int color) {
        if (w <= 0f || h <= 0f || (color >>> 24) == 0) return;
        if (!roundedShadersReady()) {
            // 手机驱动不支持 GLSL：退化成普通直角矩形，至少底色还在
            drawRect(x, y, w, h, color);
            return;
        }
        int c = ga(color);
        float px = mx(x), py = my(y), pw = mw(w), ph = mh(h);
        float s = pxScale();
        ShaderUtil sh = SH_ROUNDED;
        beginColorDraw();
        sh.bind();
        setRectUniforms(sh, px, py, pw, ph);
        sh.setUniform4f("color", cr(c), cg(c), cb(c), ca(c));
        sh.setUniform4f("radii", mw(rTL) * s, mw(rTR) * s, mw(rBR) * s, mw(rBL) * s);
        drawShaderQuad(px, py, px + pw, py + ph);
        sh.unbind();
        endColorDraw();
    }

    /** 圆角矩形描边（SDF 着色器版，描边贴在矩形内侧）。 */
    private static void drawRoundedOutlineShader(float x, float y, float w, float h,
                                                 float radius, float thickness, int color) {
        if (w <= 0f || h <= 0f || thickness <= 0f || (color >>> 24) == 0) return;
        if (!roundedShadersReady()) {
            drawBorder(x, y, w, h, thickness, color);
            return;
        }
        int c = ga(color);
        float px = mx(x), py = my(y), pw = mw(w), ph = mh(h);
        float s = pxScale();
        ShaderUtil sh = SH_ROUNDED_OUTLINE;
        beginColorDraw();
        sh.bind();
        setRectUniforms(sh, px, py, pw, ph);
        sh.setUniform4f("color", cr(c), cg(c), cb(c), ca(c));
        sh.setUniform1f("radius", mw(radius) * s);
        sh.setUniform1f("thickness", Math.max(1f, mw(thickness) * s));
        drawShaderQuad(px, py, px + pw, py + ph);
        sh.unbind();
        endColorDraw();
    }

    /** 圆角矩形四角渐变（SDF 着色器版）。cBL/cTL/cBR/cTR 依次为左下/左上/右下/右上。 */
    private static void drawRoundedGradientShader(float x, float y, float w, float h,
                                                  float radius,
                                                  int cBL, int cTL, int cBR, int cTR) {
        if (w <= 0f || h <= 0f) return;
        if (!roundedShadersReady()) {
            // 退化：取平均色画普通圆角矩形（再不可用则是直角矩形）
            drawRoundedRect(x, y, w, h, radius, interpolateColor(cTL, cBR, 0.5f));
            return;
        }
        cBL = ga(cBL);
        cTL = ga(cTL);
        cBR = ga(cBR);
        cTR = ga(cTR);
        float px = mx(x), py = my(y), pw = mw(w), ph = mh(h);
        float s = pxScale();
        ShaderUtil sh = SH_ROUNDED_GRADIENT;
        beginColorDraw();
        sh.bind();
        setRectUniforms(sh, px, py, pw, ph);
        sh.setUniform4f("color1", cr(cBL), cg(cBL), cb(cBL), ca(cBL));
        sh.setUniform4f("color2", cr(cTL), cg(cTL), cb(cTL), ca(cTL));
        sh.setUniform4f("color3", cr(cBR), cg(cBR), cb(cBR), ca(cBR));
        sh.setUniform4f("color4", cr(cTR), cg(cTR), cb(cTR), ca(cTR));
        float rPx = mw(radius) * s;
        sh.setUniform4f("radii", rPx, rPx, rPx, rPx);
        drawShaderQuad(px, py, px + pw, py + ph);
        sh.unbind();
        endColorDraw();
    }

    /** 填充圆角矩形。 */
    public static void drawRoundedRect(float x, float y, float w, float h,
                                       float radius, int color) {
        if (w <= 0 || h <= 0 || (color >>> 24) == 0) return;
        drawRoundedShader(x, y, w, h, radius, radius, radius, radius, color);
    }

    /**
     * 圆角矩形描边：先填 fill 色，再用 thickness 宽的 outline 色描一圈。
     * fillColor 传 0（alpha 0）就是纯描边。
     */
    public static void drawRoundedOutline(float x, float y, float w, float h,
                                          float radius, float thickness,
                                          int fillColor, int outlineColor) {
        if (w <= 0 || h <= 0) return;
        if ((fillColor >>> 24) != 0) {
            drawRoundedRect(x, y, w, h, radius, fillColor);
        }
        if ((outlineColor >>> 24) == 0) return;
        drawRoundedOutlineShader(x, y, w, h, radius, Math.max(0.1f, thickness), outlineColor);
    }

    // ============================================================
    //  柔和阴影（GL 近似：向外扩一圈半透明圆角矩形）
    // ============================================================

    public static void drawDropShadow(float x, float y, float w, float h,
                                      float blur, float spread, float radius) {
        drawDropShadow(x, y, w, h, blur, spread, radius, 0x80000000);
    }

    /** 指定阴影颜色（ARGB）。用扩边 + 低 alpha 的圆角矩形近似原 NanoVG box 渐变。 */
    public static void drawDropShadow(float x, float y, float w, float h,
                                      float blur, float spread, float radius, int argb) {
        if (w <= 0 || h <= 0 || (argb >>> 24) == 0) return;
        float s = Math.max(0f, spread);
        float grow = s + Math.max(0f, blur) * 0.35f;
        int outer = withAlpha(argb, 0.35f);
        drawRoundedRect(x - grow, y - grow * 0.6f + 1f, w + grow * 2f, h + grow * 1.4f,
                radius + grow, outer);
        int inner = withAlpha(argb, 0.35f);
        drawRoundedRect(x - s, y - s * 0.5f, w + s * 2f, h + s * 1.5f, radius + s, inner);
    }

    // ============================================================
    //  渐变矩形
    // ============================================================

    /** 四角渐变矩形：c1 左上 c2 左下 c3 右下 c4 右上。 */
    public static void drawGradientRect(float x, float y, float w, float h,
                                        int c1, int c2, int c3, int c4) {
        if (w <= 0 || h <= 0) return;
        quad(mx(x), my(y), mx(x + w), my(y + h), ga(c1), ga(c2), ga(c3), ga(c4));
    }

    /** 水平渐变：左 c1 → 右 c2 */
    public static void drawHorizontalGradient(float x, float y, float w, float h,
                                              int c1, int c2) {
        if (w <= 0 || h <= 0) return;
        int a = ga(c1), b = ga(c2);
        quad(mx(x), my(y), mx(x + w), my(y + h), a, a, b, b);
    }

    /** 垂直渐变：上 c1 → 下 c2 */
    public static void drawVerticalGradient(float x, float y, float w, float h,
                                            int c1, int c2) {
        if (w <= 0 || h <= 0) return;
        int a = ga(c1), b = ga(c2);
        quad(mx(x), my(y), mx(x + w), my(y + h), a, b, b, a);
    }

    // ============================================================
    //  边框
    // ============================================================

    /** 空心矩形边框 */
    public static void drawBorder(float x, float y, float w, float h,
                                  float thickness, int color) {
        drawRect(x, y, w, thickness, color);
        drawRect(x, y + h - thickness, w, thickness, color);
        drawRect(x, y + thickness, thickness, h - thickness * 2, color);
        drawRect(x + w - thickness, y + thickness, thickness, h - thickness * 2, color);
    }

    /** 填充 + 边框 */
    public static void drawBorderedRect(float x, float y, float w, float h,
                                        float thickness, int fill, int border) {
        drawRect(x, y, w, h, fill);
        drawBorder(x, y, w, h, thickness, border);
    }

    // ============================================================
    //  圆形 / 椭圆
    // ============================================================

    /** 实心圆。 */
    public static void drawCircle(float cx, float cy, float radius, int color) {
        if (radius <= 0f || (color >>> 24) == 0) return;
        if (roundedShadersReady()) {
            // 圆 = 四角半径取半宽的圆角矩形，走 SDF 着色器
            drawRoundedShader(cx - radius, cy - radius, radius * 2f, radius * 2f,
                    radius, radius, radius, radius, color);
            return;
        }
        fillRounded(mx(cx - radius), my(cy - radius), mx(cx + radius), my(cy + radius),
                mw(radius), mw(radius), mw(radius), mw(radius), ga(color));
    }

    /** 空心圆环。thickness 是环宽。 */
    public static void drawCircleOutline(float cx, float cy, float radius,
                                         float thickness, int color) {
        if (radius <= 0f || thickness <= 0f || (color >>> 24) == 0) return;
        if (roundedShadersReady()) {
            // 以原半径为中心线画环：外沿扩 thickness/2
            float ro = radius + thickness / 2f;
            drawRoundedOutlineShader(cx - ro, cy - ro, ro * 2f, ro * 2f,
                    ro, thickness, color);
            return;
        }
        float r = mw(radius);
        strokeRounded(mx(cx) - r, my(cy) - r, mx(cx) + r, my(cy) + r, r, r, r, r,
                ga(color), thickness);
    }

    public static void drawCircleSmooth(float cx, float cy, float radius, int color) {
        drawCircle(cx, cy, radius, color);
    }

    public static void drawCircleOutlineSmooth(float cx, float cy, float radius,
                                               float thickness, int color) {
        drawCircleOutline(cx, cy, radius, thickness, color);
    }

    /** 实心椭圆。 */
    public static void drawEllipse(float cx, float cy, float rx, float ry, int color) {
        if (rx <= 0f || ry <= 0f || (color >>> 24) == 0) return;
        int c = ga(color);
        beginColorDraw();
        Tessellator tess = Tessellator.getInstance();
        WorldRenderer wr = tess.getWorldRenderer();
        wr.begin(GL11.GL_TRIANGLE_FAN, DefaultVertexFormats.POSITION_COLOR);
        vertex(wr, mx(cx), my(cy), c);
        float cx0 = mx(cx), cy0 = my(cy), rx0 = mw(rx), ry0 = mh(ry);
        int seg = 28;
        for (int i = 0; i <= seg; i++) {
            float ang = (float) (Math.PI * 2 * i / seg);
            vertex(wr, cx0 + rx0 * (float) Math.cos(ang), cy0 + ry0 * (float) Math.sin(ang), c);
        }
        tess.draw();
        endColorDraw();
    }

    /** 空心椭圆。 */
    public static void drawHollowEllipse(float cx, float cy, float rx, float ry,
                                         int color, float thickness) {
        if (rx <= 0f || ry <= 0f || thickness <= 0f || (color >>> 24) == 0) return;
        int c = ga(color);
        beginColorDraw();
        GL11.glLineWidth(Math.max(1f, thickness));
        Tessellator tess = Tessellator.getInstance();
        WorldRenderer wr = tess.getWorldRenderer();
        wr.begin(GL11.GL_LINE_LOOP, DefaultVertexFormats.POSITION_COLOR);
        float cx0 = mx(cx), cy0 = my(cy), rx0 = mw(rx), ry0 = mh(ry);
        int seg = 28;
        for (int i = 0; i < seg; i++) {
            float ang = (float) (Math.PI * 2 * i / seg);
            vertex(wr, cx0 + rx0 * (float) Math.cos(ang), cy0 + ry0 * (float) Math.sin(ang), c);
        }
        tess.draw();
        GL11.glLineWidth(1f);
        endColorDraw();
    }

    // ============================================================
    //  三角形 / 线段 / 波浪
    // ============================================================

    public static void drawTriangle(float x1, float y1, float x2, float y2,
                                    float x3, float y3, int color) {
        if ((color >>> 24) == 0) return;
        int c = ga(color);
        beginColorDraw();
        Tessellator tess = Tessellator.getInstance();
        WorldRenderer wr = tess.getWorldRenderer();
        wr.begin(GL11.GL_TRIANGLES, DefaultVertexFormats.POSITION_COLOR);
        vertex(wr, mx(x1), my(y1), c);
        vertex(wr, mx(x2), my(y2), c);
        vertex(wr, mx(x3), my(y3), c);
        tess.draw();
        endColorDraw();
    }

    /** 线段（Scaffold 进度面板等）。 */
    public static void drawLine(float x1, float y1, float x2, float y2,
                                float stroke, int color) {
        if ((color >>> 24) == 0) return;
        int c = ga(color);
        beginColorDraw();
        GL11.glLineWidth(Math.max(1f, stroke));
        Tessellator tess = Tessellator.getInstance();
        WorldRenderer wr = tess.getWorldRenderer();
        wr.begin(GL11.GL_LINES, DefaultVertexFormats.POSITION_COLOR);
        vertex(wr, mx(x1), my(y1), c);
        vertex(wr, mx(x2), my(y2), c);
        tess.draw();
        GL11.glLineWidth(1f);
        endColorDraw();
    }

    /** 正弦波浪线：从 (startX, centerY) 向右延伸 length，振幅 amp、波长 period。 */
    public static void drawWave(float startX, float centerY, float length,
                                float amp, float period, float stroke, int color) {
        if (length <= 0.01f || (color >>> 24) == 0 || period <= 0.01f) return;
        final float step = Math.max(0.5f, Math.min(1.5f, period / 32f));
        final double twoPi = Math.PI * 2.0;
        int c = ga(color);
        beginColorDraw();
        GL11.glLineWidth(Math.max(1f, stroke));
        Tessellator tess = Tessellator.getInstance();
        WorldRenderer wr = tess.getWorldRenderer();
        wr.begin(GL11.GL_LINE_STRIP, DefaultVertexFormats.POSITION_COLOR);
        vertex(wr, mx(startX), my(centerY), c);
        for (float d = step; d < length; d += step) {
            float py = centerY - (float) Math.sin((d / period) * twoPi) * amp;
            vertex(wr, mx(startX + d), my(py), c);
        }
        float endY = centerY - (float) Math.sin((length / period) * twoPi) * amp;
        vertex(wr, mx(startX + length), my(endY), c);
        tess.draw();
        GL11.glLineWidth(1f);
        endColorDraw();
    }

    // ============================================================
    //  Scissor（嵌套安全）
    // ============================================================

    private static final Deque<int[]> SCISSOR_STACK = new ArrayDeque<int[]>();

    /** 开启裁剪（支持嵌套，与 disableScissor 成对）。 */
    public static void enableScissor(float x, float y, float w, float h) {
        if (w <= 0 || h <= 0) return;
        int f = getGuiScale();
        int screenH = mc == null ? 0 : mc.displayHeight;

        int sx = Math.round(mx(x) * f);
        int sy = screenH - Math.round((my(y) + mh(h)) * f);
        int sw = Math.round(mw(w) * f);
        int sh = Math.round(mh(h) * f);

        int[] prev = SCISSOR_STACK.peek();
        if (prev != null) {
            int nx0 = Math.max(prev[0], sx);
            int ny0 = Math.max(prev[1], sy);
            int nx1 = Math.min(prev[0] + prev[2], sx + sw);
            int ny1 = Math.min(prev[1] + prev[3], sy + sh);
            sx = nx0;
            sy = ny0;
            sw = Math.max(0, nx1 - nx0);
            sh = Math.max(0, ny1 - ny0);
        }
        SCISSOR_STACK.push(new int[]{sx, sy, sw, sh});
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(sx, sy, sw, sh);
    }

    public static void disableScissor() {
        if (!SCISSOR_STACK.isEmpty()) {
            SCISSOR_STACK.pop();
        }
        int[] prev = SCISSOR_STACK.peek();
        if (prev == null) {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
        } else {
            GL11.glScissor(prev[0], prev[1], prev[2], prev[3]);
        }
    }

    // ============================================================
    //  文字（原版 FontRenderer，按 size 缩放）
    // ============================================================

    /** 原版字体的标称字高（px）。RenderUtil 的 size 以它为单位换算缩放。 */
    private static final float BASE_TEXT_HEIGHT = 9f;

    private static void drawTextImpl(String text, float x, float y, int color,
                                     float size, Font font, boolean shadow) {
        if (text == null || text.isEmpty()) return;
        FontRenderer fr = fr();
        if (fr == null) return;
        Transform t = cur();
        float scale = size / BASE_TEXT_HEIGHT;
        // pushScale 同时作用于位置与字号；getStringWidth 也乘了 cur().sx，两边必须一致，
        // 否则 HUD / ClickGui 缩放后文字会显得过大并溢出面板。
        float scaleX = scale * t.sx;
        float scaleY = scale * t.sy;
        if (scaleX <= 0f || scaleY <= 0f) return;
        int c = ga(color);

        boolean prevBlend = GL11.glIsEnabled(GL11.GL_BLEND);
        GlStateManager.pushMatrix();
        GlStateManager.translate(mx(x), my(y), 0f);
        GlStateManager.scale(scaleX, scaleY, 1f);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                GL11.GL_ONE, GL11.GL_ZERO);
        GlStateManager.color(1f, 1f, 1f, 1f);
        fr.drawString(text, 0f, 0f, c, shadow);
        GlStateManager.popMatrix();
        // 不能无条件 disableBlend：后面紧跟着的原版血条/聊天需要混合开启
        if (prevBlend) GlStateManager.enableBlend();
        else GlStateManager.disableBlend();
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

    /** 画带 § 格式化代码的文字，可指定字体（GL 版统一走原版字体）。 */
    public static void drawStringFormatted(String text, float x, float y, int color,
                                           float size, boolean shadow, Font font) {
        drawTextImpl(text, x, y, color, size, font, shadow);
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

    /** 文字宽度（任意时刻可调用）。 */
    public static float getStringWidth(String text, float size) {
        return getStringWidth(text, size, FONT_REGULAR);
    }

    public static float getStringWidth(String text, float size, Font font) {
        if (text == null || text.isEmpty()) return 0f;
        FontRenderer fr = fr();
        if (fr == null) return 0f;
        float w;
        try {
            w = fr.getStringWidth(text);
        } catch (Throwable t) {
            w = text.length() * 6f;
        }
        return w * (size / BASE_TEXT_HEIGHT) * cur().sx;
    }

    /** 文字高度（行高）。 */
    public static float getStringHeight(float size) {
        return getTextHeight(size, FONT_REGULAR);
    }

    public static float getTextHeight(float size, Font font) {
        return size;
    }

    // ============================================================
    //  SVG（已无矢量光栅器：空操作，保留签名）
    // ============================================================

    /** 正方形绘制。GL 版无 SVG：空操作。 */
    public static void drawSvg(String resource, float x, float y, float size, int color) {
    }

    public static void drawSvg(String resource, float x, float y, float w, float h, int color) {
    }

    /** 等比缩放进 box（GL 版无 SVG：空操作）。 */
    public static void drawSvgFit(String resource, float x, float y, float boxW, float boxH, int color) {
    }

    /** 水平居中（GL 版无 SVG：空操作）。 */
    public static void drawSvgCentered(String resource, float centerX, float y,
                                       float w, float h, int color) {
    }

    // ============================================================
    //  图片（原版纹理 GL 绘制）
    // ============================================================

    /** 绘制图片（拉伸到 x,y,w,h） */
    public static void drawImage(ResourceLocation res, float x, float y, float w, float h) {
        if (res == null || w <= 0 || h <= 0) return;
        GlStateManager.color(1f, 1f, 1f, 1f);
        mc.getTextureManager().bindTexture(res);
        Gui.drawModalRectWithCustomSizedTexture((int) mx(x), (int) my(y), 0, 0,
                (int) mw(w), (int) mh(h), mw(w), mh(h));
    }

    /** 绘制图片带颜色 */
    public static void drawImage(ResourceLocation res, float x, float y, float w, float h, int color) {
        if (res == null || w <= 0 || h <= 0) return;
        GlStateManager.color((color >> 16 & 0xFF) / 255f,
                (color >> 8 & 0xFF) / 255f,
                (color & 0xFF) / 255f,
                (color >>> 24 & 0xFF) / 255f * globalAlpha);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                GL11.GL_ONE, GL11.GL_ZERO);
        mc.getTextureManager().bindTexture(res);
        Gui.drawModalRectWithCustomSizedTexture((int) mx(x), (int) my(y), 0, 0,
                (int) mw(w), (int) mh(h), mw(w), mh(h));
        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    /** 指定 UV 范围画一块纹理矩形。 */
    public static void drawTexturedRect(float x, float y, float w, float h,
                                        float u0, float v0, float u1, float v1,
                                        int textureId) {
        if (w <= 0 || h <= 0) return;
        GlStateManager.enableBlend();
        GlStateManager.enableTexture2D();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.bindTexture(textureId);

        Tessellator tess = Tessellator.getInstance();
        WorldRenderer wr = tess.getWorldRenderer();
        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);

        float x0 = mx(x), y0 = my(y), x1 = mx(x + w), y1 = my(y + h);
        wr.pos(x0, y1, 0).tex(u0, v1).endVertex();
        wr.pos(x1, y1, 0).tex(u1, v1).endVertex();
        wr.pos(x1, y0, 0).tex(u1, v0).endVertex();
        wr.pos(x0, y0, 0).tex(u0, v0).endVertex();

        tess.draw();

        GlStateManager.disableBlend();
    }

    // ============================================================
    //  Blur（GL 版不可用：回退纯色底）
    // ============================================================

    /**
     * 圆角毛玻璃背景： GL 版没有模糊管线，回退为纯色圆角矩形。
     *
     * @return 恒为 false（表示未画模糊，已回退）
     */
    public static boolean drawBlurBackground(float x, float y, float w, float h,
                                             float radius, int fallbackColor) {
        drawRoundedRect(x, y, w, h, radius, fallbackColor);
        return false;
    }

    /** 圆角面板：直接画半透明底色（无模糊）。 */
    public static void drawRoundedRectWithBlur(float x, float y, float w, float h,
                                               float radius, int color) {
        drawRoundedRect(x, y, w, h, radius, color);
    }

    // ============================================================
    //  颜色工具（纯函数，即时返回）
    // ============================================================

    /** 线性插值两个颜色 */
    public static int interpolateColor(int c1, int c2, float t) {
        t = Math.max(0f, Math.min(1f, t));

        int a1 = (c1 >>> 24) & 0xFF, r1 = (c1 >> 16) & 0xFF,
                g1 = (c1 >> 8) & 0xFF, b1 = c1 & 0xFF;
        int a2 = (c2 >>> 24) & 0xFF, r2 = (c2 >> 16) & 0xFF,
                g2 = (c2 >> 8) & 0xFF, b2 = c2 & 0xFF;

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
        int g = (int) (((color >> 8) & 0xFF) * factor);
        int b = (int) ((color & 0xFF) * factor);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    // ============================================================
    //  彩虹 / 渐变字体
    // ============================================================

    /** HSV → ARGB 整数（alpha=255）。 */
    public static int hsvToRGB(float h, float s, float v) {
        h = h - (float) Math.floor(h);
        s = Math.max(0f, Math.min(1f, s));
        v = Math.max(0f, Math.min(1f, v));
        return 0xFF000000 | (Color.HSBtoRGB(h, s, v) & 0xFFFFFF);
    }

    /** 两色线性插值（含 alpha）。 */
    public static int fadeColor(int c1, int c2, double ratio) {
        int a = c1 >> 24 & 0xFF;
        int r = c1 >> 16 & 0xFF;
        int g = c1 >> 8 & 0xFF;
        int b = c1 & 0xFF;
        int a2 = c2 >> 24 & 0xFF;
        int r2 = c2 >> 16 & 0xFF;
        int g2 = c2 >> 8 & 0xFF;
        int b2 = c2 & 0xFF;
        if (a == 0 && a2 == 0) {
            a = 255;
            a2 = 255;
        }
        a += (int) ((a2 - a) * ratio);
        r += (int) ((r2 - r) * ratio);
        g += (int) ((g2 - g) * ratio);
        b += (int) ((b2 - b) * ratio);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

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

    /** 逐字符横向渐变文字。 */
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

    /** 呼吸 Fade 文字。 */
    public static void drawFadeString(String text, float x, float y, float size,
                                      int c1, int c2, long periodMs) {
        double phase = ((System.currentTimeMillis() % periodMs) / (double) periodMs) * 2.0;
        double ratio = phase <= 1.0 ? phase : 2.0 - phase;
        int color = fadeColor(c1, c2, ratio);
        drawString(text, x, y, color, size);
    }

    /** Fade 默认周期 2000ms，暗色为基色的 60%。 */
    public static void drawFadeString(String text, float x, float y, float size, int baseColor) {
        int dark = darker(baseColor, 0.6f);
        drawFadeString(text, x, y, size, dark, baseColor, 2000L);
    }

    /** 单行彩虹字的总宽度。 */
    public static float getRainbowStringWidth(String text, float size) {
        if (text == null || text.isEmpty()) return 0f;
        float w = 0f;
        for (int i = 0; i < text.length(); i++) {
            w += getStringWidth(String.valueOf(text.charAt(i)), size, FONT_REGULAR);
        }
        return w;
    }

    // ---------- 四角不同半径圆角矩形 ----------

    public static void drawRoundedRectVaried(float x, float y, float w, float h,
                                             int color,
                                             float rTL, float rTR, float rBR, float rBL) {
        if (w <= 0 || h <= 0 || (color >>> 24) == 0) return;
        drawRoundedShader(x, y, w, h, rTL, rTR, rBR, rBL, color);
    }

    // ---------- 空心圆角矩形 ----------

    public static void drawHollowRoundRect(float x, float y, float w, float h,
                                           int color, float radius, float thickness) {
        if (w <= 0 || h <= 0 || thickness <= 0f || (color >>> 24) == 0) return;
        drawRoundedOutlineShader(x, y, w, h, radius, Math.max(0.1f, thickness), color);
    }

    // ---------- Direction 版渐变 ----------

    /** 按方向绘制线性渐变矩形。 */
    public static void drawGradientRect(float x, float y, float w, float h,
                                        int c1, int c2,
                                        NanoVGHelper.GradientDirection direction) {
        if (w <= 0 || h <= 0) return;
        drawDirectionalGradient(x, y, w, h, c1, c2, direction, 0f);
    }

    /** 圆角渐变矩形（Direction 版）：GL 版用两端插值的纯色圆角矩形近似。 */
    public static void drawGradientRoundedRect(float x, float y, float w, float h,
                                               int c1, int c2, float radius,
                                               NanoVGHelper.GradientDirection direction) {
        if (w <= 0 || h <= 0) return;
        drawDirectionalGradient(x, y, w, h, c1, c2, direction, radius);
    }

    /**
     * @param radius <= 0 时按直角矩形绘制（四角渐变映射）；> 0 时圆角 + 平均色
     */
    private static void drawDirectionalGradient(float x, float y, float w, float h,
                                                int c1, int c2,
                                                NanoVGHelper.GradientDirection direction,
                                                float radius) {
        int cTL, cTR, cBL, cBR;
        int mid = interpolateColor(c1, c2, 0.5f);
        if (direction == null) direction = NanoVGHelper.GradientDirection.DOWN;
        switch (direction) {
            case UP:
                cTL = c2; cTR = c2; cBL = c1; cBR = c1;
                break;
            case LEFT:
                cTL = c2; cBL = c2; cTR = c1; cBR = c1;
                break;
            case RIGHT:
                cTL = c1; cBL = c1; cTR = c2; cBR = c2;
                break;
            case DIAGONAL_DOWN:
                cTL = c1; cTR = mid; cBL = mid; cBR = c2;
                break;
            case DIAGONAL_UP:
                cTL = mid; cTR = c2; cBL = c1; cBR = mid;
                break;
            case DOWN:
            default:
                cTL = c1; cTR = c1; cBL = c2; cBR = c2;
                break;
        }
        if (radius > 0f) {
            drawRoundedGradientShader(x, y, w, h, radius, cBL, cTL, cBR, cTR);
            return;
        }
        drawGradientRect(x, y, w, h, cTL, cBL, cBR, cTR);
    }

    // ---------- HSB 色相条 ----------

    /** HSB 色相+明度选择框：GL 版画成横向色相渐变条（每段 24 列）。 */
    public static void drawHSBBox(float x, float y, float w, float h, int colorTarget) {
        if (w <= 0 || h <= 0) return;
        int segments = 24;
        for (int i = 0; i < segments; i++) {
            int c1 = fromHSB(i / (float) segments, 1f, 1f, 255);
            int c2 = fromHSB((i + 1) / (float) segments, 1f, 1f, 255);
            drawHorizontalGradient(x + w * i / segments, y, w / segments + 0.5f, h, c1, c2);
        }
    }

    // ---------- 原始文字 ----------

    public static void drawRawText(String text, float x, float y, int color,
                                   float size, Font font) {
        drawTextImpl(text, x, y, color, size, font, false);
    }

    public static void drawRawTextWithFormatting(String text, float x, float y,
                                                 int color, float size, Font font) {
        drawTextImpl(text, x, y, color, size, font, false);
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
        List<String> lines = wrapLines(text, width, size);
        float lh = lineHeight > 0f ? lineHeight : getTextHeight(size, font);
        for (int i = 0; i < lines.size(); i++) {
            drawTextImpl(lines.get(i), x, y + i * lh, color, size, font, false);
        }
    }

    // ---------- 换行测量 ----------

    public static float[] getWrappedStringBounds(String text, float width,
                                                 float size, Font font) {
        return getWrappedStringBounds(text, width, size, 0f, font);
    }

    public static float[] getWrappedStringBounds(String text, float width, float size,
                                                 float lineHeight, Font font) {
        if (text == null || text.isEmpty()) return new float[]{0f, 0f, 0f, 0f};
        List<String> lines = wrapLines(text, width, size);
        float lh = lineHeight > 0f ? lineHeight : getTextHeight(size, font);
        float maxW = 0f;
        for (String l : lines) {
            maxW = Math.max(maxW, getStringWidth(l, size, font));
        }
        float h = lines.size() * lh;
        return new float[]{0f, 0f, maxW, h};
    }

    public static float getWrappedStringHeight(String text, float width,
                                               float size, float lineHeight, Font font) {
        if (text == null || text.isEmpty()) return 0f;
        List<String> lines = wrapLines(text, width, size);
        float lh = lineHeight > 0f ? lineHeight : getTextHeight(size, font);
        return lines.size() * lh;
    }

    public static float getWrappedStringWidth(String text, float width,
                                              float size, Font font) {
        return getWrappedStringWidth(text, width, size, 0f, font);
    }

    public static float getWrappedStringWidth(String text, float width, float size,
                                              float lineHeight, Font font) {
        if (text == null || text.isEmpty()) return 0f;
        List<String> lines = wrapLines(text, width, size);
        float maxW = 0f;
        for (String l : lines) {
            maxW = Math.max(maxW, getStringWidth(l, size, font));
        }
        return maxW;
    }

    /**
     * 按宽度折行：优先用原版 {@code fontRendererObj.listFormattedStringToWidth}，
     * 字号换算后得到「原版像素」宽度。
     */
    private static List<String> wrapLines(String text, float width, float size) {
        List<String> out = new ArrayList<String>();
        if (text == null || text.isEmpty()) return out;
        FontRenderer fr = fr();
        if (fr == null) {
            out.add(text);
            return out;
        }
        float scale = size / BASE_TEXT_HEIGHT;
        if (scale <= 0f) scale = 1f;
        int wrapWidth = Math.max(1, (int) (width / (scale * cur().sx)));
        try {
            @SuppressWarnings("unchecked")
            List<String> lines = fr.listFormattedStringToWidth(text, wrapWidth);
            if (lines != null) {
                for (Object o : lines) out.add(String.valueOf(o));
            }
        } catch (Throwable t) {
            out.add(text);
        }
        if (out.isEmpty()) out.add(text);
        return out;
    }

    // ============================================================
    //  世界坐标 → 屏幕坐标
    // ============================================================

    /**
     * 把世界坐标投影成屏幕逻辑像素坐标（左上 0,0）。
     * 返回 null 表示在相机背后或不可见。
     */
    public static Vec3 project(final float factor, final double x, final double y, final double z) {
        java.nio.FloatBuffer out = BufferUtils.createFloatBuffer(3);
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

    /** 屏幕坐标。 */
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
        if (projected.zCoord < -1 || projected.zCoord > 1) return null;
        return new ScreenPos((float) projected.xCoord, (float) projected.yCoord);
    }

    // ============================================================
    //  带模糊的矩形（GL 版：忽略 blur，直接画）
    // ============================================================

    public static void drawRectWithBlur(float x, float y, float w, float h, int color, float blurRadius) {
        drawRect(x, y, w, h, color);
    }

    public static void drawRoundedOutlineWithBlur(float x, float y, float w, float h,
                                                  float radius, float thickness,
                                                  int fillColor, int outlineColor) {
        drawRoundedOutline(x, y, w, h, radius, thickness, fillColor, outlineColor);
    }

    public static void drawRoundedRectVariedWithBlur(float x, float y, float w, float h,
                                                     int color,
                                                     float rTL, float rTR, float rBR, float rBL) {
        drawRoundedRectVaried(x, y, w, h, color, rTL, rTR, rBR, rBL);
    }

    public static void drawGradientRectWithBlur(float x, float y, float w, float h,
                                                int c1, int c2, int c3, int c4, float blurRadius) {
        drawGradientRect(x, y, w, h, c1, c2, c3, c4);
    }

    public static void drawHorizontalGradientWithBlur(float x, float y, float w, float h,
                                                      int c1, int c2, float blurRadius) {
        drawHorizontalGradient(x, y, w, h, c1, c2);
    }

    public static void drawVerticalGradientWithBlur(float x, float y, float w, float h,
                                                    int c1, int c2, float blurRadius) {
        drawVerticalGradient(x, y, w, h, c1, c2);
    }

    public static void drawBorderedRectWithBlur(float x, float y, float w, float h,
                                                float thickness, int fill, int border,
                                                float blurRadius) {
        drawBorderedRect(x, y, w, h, thickness, fill, border);
    }

    public static void drawGradientRectWithBlur(float x, float y, float w, float h,
                                                int c1, int c2,
                                                NanoVGHelper.GradientDirection direction,
                                                float blurRadius) {
        drawGradientRect(x, y, w, h, c1, c2, direction);
    }

    public static void drawGradientRoundedRectWithBlur(float x, float y, float w, float h,
                                                       int c1, int c2, float radius,
                                                       NanoVGHelper.GradientDirection direction) {
        drawGradientRoundedRect(x, y, w, h, c1, c2, radius, direction);
    }

    // ============================================================
    //  3D 实体框
    // ============================================================

    public static void drawEntity(final Entity entity, final Color color) {
        final AxisAlignedBB axisAlignedBB = getEntityAABB(entity);
        drawAxisAlignedBB(
                new AxisAlignedBB(axisAlignedBB.minX, axisAlignedBB.minY, axisAlignedBB.minZ,
                        axisAlignedBB.maxX, axisAlignedBB.maxY + 0.1, axisAlignedBB.maxZ),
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
        final WorldRenderer wr = tessellator.getWorldRenderer();

        wr.begin(7, DefaultVertexFormats.POSITION);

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
        wr.pos(bb.minX, bb.minY, bb.minZ).endVertex();
        wr.pos(bb.minX, bb.minY, bb.maxZ).endVertex();
        wr.pos(bb.maxX, bb.minY, bb.maxZ).endVertex();
        wr.pos(bb.maxX, bb.minY, bb.minZ).endVertex();

        wr.pos(bb.minX, bb.minY, bb.minZ).endVertex();
        wr.pos(bb.maxX, bb.minY, bb.minZ).endVertex();
        wr.pos(bb.maxX, bb.minY, bb.maxZ).endVertex();
        wr.pos(bb.minX, bb.minY, bb.maxZ).endVertex();
        wr.pos(bb.minX, bb.maxY, bb.minZ).endVertex();
        wr.pos(bb.minX, bb.maxY, bb.maxZ).endVertex();
        wr.pos(bb.maxX, bb.maxY, bb.maxZ).endVertex();
        wr.pos(bb.maxX, bb.maxY, bb.minZ).endVertex();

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
}
