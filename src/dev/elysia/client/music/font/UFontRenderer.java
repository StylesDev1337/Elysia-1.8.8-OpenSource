package dev.elysia.client.music.font;

import dev.elysia.client.nvg.NanoVGQueue;
import org.lwjgl.nanovg.NVGColor;

import static org.lwjgl.nanovg.NanoVG.*;

/**
 * Aluminium MusicPlayer 的 {@code UFontRenderer} 的 NanoVG 实现。
 *
 * <p>原版用 AWT 光栅化字形 + GL 纹理绘制；这里改成直接把文字画进 Elysia 的 NanoVG 帧，
 * 接口（drawString / drawCenteredString* / trimString / drawTrimString / getHeight）保持一致。
 */
public class UFontRenderer {

    private final String name;
    private final float size;
    /** 近似行高（与原版 StringCache.height 的 2 倍缩放约定对齐） */
    private final int lineHeight;

    public UFontRenderer(String name, int size) {
        this.name = name;
        this.size = size;
        this.lineHeight = Math.round(size * 2.0f);
    }

    private static void fill(long vg, int argb) {
        NVGColor c = NVGColor.calloc();
        c.r(((argb >> 16) & 0xFF) / 255f)
                .g(((argb >> 8) & 0xFF) / 255f)
                .b((argb & 0xFF) / 255f)
                .a(((argb >>> 24) & 0xFF) / 255f);
        nvgFillColor(vg, c);
        c.free();
    }

    public int getStringWidth(String text) {
        if (text == null || text.isEmpty()) return 0;
        long vg = NanoVGQueue.vg();
        nvgFontFaceId(vg, MusicFonts.id(vg, name));
        nvgFontSize(vg, size);
        float[] bounds = new float[4];
        nvgTextBounds(vg, 0, 0, text, bounds);
        return Math.round(bounds[2] - bounds[0]);
    }

    public int getHeight() {
        return lineHeight / 2;
    }

    public int drawString(String text, float x, float y, int color) {
        return drawString(text, x, y, color, false);
    }

    public int drawString(String text, float x, int y, int color) {
        return drawString(text, x, (float) y, color, false);
    }

    public int drawString(String text, float x, float y, int color, boolean dropShadow) {
        if (text == null || text.isEmpty()) return 0;
        final String t = text;
        final int argb = color;
        final float fx = x, fy = y;
        NanoVGQueue.nvg(() -> {
            long vg = NanoVGQueue.vg();
            nvgFontFaceId(vg, MusicFonts.id(vg, name));
            nvgFontSize(vg, size);
            nvgTextAlign(vg, NVG_ALIGN_LEFT | NVG_ALIGN_TOP);
            if (dropShadow && ((argb >>> 24) & 0xFF) > 50) {
                fill(vg, (20 << 16) | (20 << 8) | 20 | (((argb >>> 24) & 0xFF) << 24));
                nvgText(vg, fx + 0.5f, fy + 0.5f, t);
            }
            fill(vg, argb);
            nvgText(vg, fx, fy, t);
        });
        return getStringWidth(text);
    }

    public void drawCenteredString(String text, float x, float y, int color) {
        drawString(text, x - getStringWidth(text) / 2f, y - lineHeight / 4f - 1f, color, false);
    }

    public void drawCenteredStringH(String text, float x, float y, int color) {
        drawString(text, x - getStringWidth(text) / 2f, y, color, false);
    }

    public void drawCenteredStringV(String text, float x, float y, int color) {
        drawString(text, x, y - lineHeight / 4f - 1f, color, false);
    }

    public String trimStringToWidth(String text, float width) {
        return trimString(text, width, false, false);
    }

    public String trimString(String text, float width, boolean more, boolean reverse) {
        if (text == null) return "";
        String realText = reverse ? new StringBuilder(text).reverse().toString() : text;
        StringBuilder stringbuilder = new StringBuilder();
        for (char c : realText.toCharArray()) {
            if (getStringWidth(stringbuilder.toString() + c) < width)
                stringbuilder.insert(reverse ? 0 : stringbuilder.length(), c);
            else
                break;
        }
        if (more) {
            if (!stringbuilder.toString().equals(text)) {
                int extraWidth = getStringWidth("...");
                while (stringbuilder.length() > 0 && getStringWidth(stringbuilder.toString()) > width - extraWidth) {
                    stringbuilder.deleteCharAt(reverse ? 0 : stringbuilder.length() - 1);
                }
            }
        }
        boolean trimmed = !stringbuilder.toString().equals(text);
        return (more && reverse && trimmed ? "..." : "") + stringbuilder + (more && !reverse && trimmed ? "..." : "");
    }

    /** 自动换行绘制，返回结束时的 y 坐标。 */
    public float drawTrimString(String text, float x, float y, float maxWidth, int maxRows, float gap, int color) {
        float currentY = y;
        int row = 1;
        String rest = text == null ? "" : text;
        while (row <= maxRows) {
            String toRender = trimString(rest, maxWidth, row == maxRows, false);
            rest = rest.replace(toRender.replace("...", ""), "");
            drawString(toRender, x, currentY, color);
            currentY += toRender.isEmpty() ? 0 : getHeight() + gap;
            row++;
        }
        return currentY;
    }
}
