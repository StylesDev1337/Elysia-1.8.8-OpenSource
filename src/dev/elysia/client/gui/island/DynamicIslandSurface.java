package dev.elysia.client.gui.island;

import static dev.elysia.client.gui.island.DynamicIslandState.*;

import cc.polyfrost.oneconfig.renderer.font.Font;
import cc.polyfrost.oneconfig.renderer.font.Fonts;
import dev.elysia.client.nvg.render.RenderUtil;
import net.minecraft.client.Minecraft;

/**
 * 灵动岛渲染面 —— Elysia 实现。
 *
 * 后端：RenderUtil（NanoVG 壳）—— 圆角矩形 / 文字 / SVG / 线段全部进
 * NanoVGQueue，每帧统一开一个 nvg 帧画完；模糊走 BlurRenderer（GL 队列）。
 *
 * 坐标：GuiScreen 逻辑像素。
 */
public final class DynamicIslandSurface implements DynamicIslandPainter.Surface {

    private final Minecraft mc = Minecraft.getMinecraft();

    // 字重映射：大字号（标题/主数值）用 Bold，小字号（辅助信息）用 Medium
    private static Font fontOf(float size) {
        return size >= 14f ? Fonts.SPACE_GROTESK_BOLD : Fonts.SPACE_GROTESK_MEDIUM;
    }

    // ============================================================
    //  文字
    // ============================================================

    @Override
    public float measure(String text, float size) {
        if (text == null || text.isEmpty()) return 0f;
        return RenderUtil.getStringWidth(text, size, fontOf(size));
    }

    @Override
    public void text(String text, float x, float centerY, float size, int color) {
        if (text == null || text.isEmpty()) return;
        RenderUtil.drawStringVCentered(text, x, centerY, color, size, fontOf(size));
    }

    @Override
    public float measure(String text, float size, Font font) {
        if (text == null || text.isEmpty()) return 0f;
        return RenderUtil.getStringWidth(text, size, font);
    }

    @Override
    public void text(String text, float x, float centerY, float size, int color, Font font) {
        if (text == null || text.isEmpty()) return;
        RenderUtil.drawStringVCentered(text, x, centerY, color, size, font);
    }

    // ============================================================
    //  图元
    // ============================================================

    @Override
    public void rounded(float x, float y, float w, float h, float radius, int color) {
        if (w <= 0 || h <= 0) return;
        RenderUtil.drawRoundedRect(x, y, w, h, radius, color);
    }

    @Override
    public void line(float x1, float y1, float x2, float y2, float stroke, int color) {
        RenderUtil.drawLine(x1, y1, x2, y2, stroke, color);
    }

    @Override
    public void wave(float startX, float centerY, float length,
                     float amp, float period, float stroke, int color) {
        RenderUtil.drawWave(startX, centerY, length, amp, period, stroke, color);
    }

    /**
     * 分层阴影：从最外层到最内层逐层画圆角矩形（不做挖孔），
     * 中心重叠区域会被随后绘制的底壳覆盖。
     */
    @Override
    public void shadow(float x, float y, float w, float h, float radius) {
        for (float spread = DynamicIslandPainter.SHADOW_EXTENT;
             spread > 0; spread -= DynamicIslandPainter.SHADOW_STEP) {
            int layer = DynamicIslandPainter.shadowLayer(spread);
            if (layer == 0) continue;
            rounded(x - spread, y - spread, w + 2 * spread, h + 2 * spread, radius + spread, layer);
        }
    }

    // ============================================================
    //  模糊
    // ============================================================

    @Override
    public boolean blur(float x, float y, float w, float h, float radius) {
        // 现场区域拷贝管线：只拷目标区域，失败自动熔断回退纯色底。
        if (!DynamicIslandManager.islandBlur) return false;
        return RenderUtil.drawBlurBackground(x, y, w, h, radius, 0x80101010);
    }

    // ============================================================
    //  嵌套裁剪
    // ============================================================

    /**
     * 嵌套裁剪：RenderUtil 的 scissor 走 NanoVG save/intersect/restore，
     * 天然支持嵌套（paintContent 一层 + 每行一层）。
     */
    @Override
    public void clip(float x, float y, float w, float h, Runnable content) {
        if (w <= 0 || h <= 0) return;
        RenderUtil.enableScissor(x, y, w, h);
        try {
            content.run();
        } finally {
            RenderUtil.disableScissor();
        }
    }

    // ============================================================
    //  图标（简化图形近似原矢量路径，24x24 设计稿缩放到 size）
    // ============================================================

    @Override
    public void symbol(DynamicIslandStatus.Symbol symbol, float x, float y, float size, int color) {
        // HUD 图标统一用 SVG（logo / user / ping / fps），按比例居中
        String icon = iconFor(symbol);
        if (icon != null) {
            RenderUtil.drawSvgFit(icon, x, y, size, size, color);
            return;
        }

        // 没有对应 SVG 的（BED）继续用基础图形近似
        RenderUtil.drawRoundedRect(x + size * 0.04f, y + size * 0.42f,
                size * 0.92f, size * 0.30f, size * 0.08f, color);
        RenderUtil.drawRoundedRect(x + size * 0.04f, y + size * 0.20f,
                size * 0.16f, size * 0.36f, size * 0.07f, color);
        RenderUtil.drawCircle(x + size * 0.30f, y + size * 0.34f, size * 0.10f, color);
    }

    /** Symbol → SVG 资源（assets/Elysia/svg/*.svg）。 */
    private static String iconFor(DynamicIslandStatus.Symbol symbol) {
        switch (symbol) {
            case CHROME:  return "newlogo.svg";
            case USER:    return "user.svg";
            case LINK:    return "ping.svg";
            case REFRESH: return "fps.svg";
            default:      return null;
        }
    }
}
