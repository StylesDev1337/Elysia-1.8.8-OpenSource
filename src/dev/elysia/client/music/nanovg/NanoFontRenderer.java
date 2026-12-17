package dev.elysia.client.music.nanovg;

import dev.elysia.client.music.font.MusicFonts;
import dev.elysia.client.nvg.NanoVGQueue;
import org.lwjgl.nanovg.NVGColor;

import java.awt.Color;

import static org.lwjgl.nanovg.NanoVG.*;

/**
 * Aluminium 的 NanoFontRenderer（NanoVG 原生文字），适配到 Elysia 的 NanoVG 队列。
 * 字号沿用 Aluminium 的约定：实际像素 = size / 2。
 */
public class NanoFontRenderer {
    private final String name;
    private final String face;
    private final NanoFontRenderer boldRenderer;
    private float size = 16f;

    public String getName() {
        return name;
    }

    public void setSize(float size) {
        this.size = size;
    }

    public NanoFontRenderer(String name, String fileName) {
        this.name = name;
        this.face = fileName;
        this.boldRenderer = new NanoFontRenderer(name + "-bold", fileName + "-bold", this);
    }

    private NanoFontRenderer(String name, String fileName, NanoFontRenderer plain) {
        this.name = name;
        this.face = fileName;
        this.boldRenderer = this;
    }

    public NanoFontRenderer bold() {
        return boldRenderer;
    }

    private static void fill(long vg, Color color) {
        NVGColor c = NVGColor.calloc();
        c.r(color.getRed() / 255f).g(color.getGreen() / 255f).b(color.getBlue() / 255f).a(color.getAlpha() / 255f);
        nvgFillColor(vg, c);
        c.free();
    }

    public float getHeight(float size) {
        String sample = "AaBbCcDdEeFfGgJjYy";
        long vg = NanoVGQueue.vg();
        nvgFontFaceId(vg, MusicFonts.id(vg, face));
        nvgFontSize(vg, size / 2f);
        float[] bounds = new float[4];
        nvgTextBounds(vg, 0, 0, sample, bounds);
        return (bounds[3] - bounds[1]);
    }

    public float getHeight(String text, float size) {
        if (text == null) return 0f;
        if (text.isEmpty()) return getHeight(size);
        long vg = NanoVGQueue.vg();
        nvgFontFaceId(vg, MusicFonts.id(vg, face));
        nvgFontSize(vg, size / 2f);
        float[] bounds = new float[4];
        nvgTextBounds(vg, 0, 0, text, bounds);
        return (bounds[3] - bounds[1]);
    }

    public float calculateChunkHeight(String text, float maxWidth, int maxRows, float gap, float size) {
        float currentY = 0f;
        int row = 1;
        String rest = text == null ? "" : text;
        while (row <= maxRows) {
            String toRender = trimStringToWidth(rest, maxWidth, size, false, row == maxRows);
            rest = rest.replace(toRender.replace("...", ""), "");
            currentY += toRender.isEmpty() ? 0 : getHeight(toRender, size) + gap;
            row++;
        }
        return currentY;
    }

    /** 自动换行绘制，返回占用高度。 */
    public float drawTrimString(String text, float x, float y, float maxWidth, int maxRows, float gap, float size, int align, Color color) {
        float currentY = y;
        int row = 1;
        String rest = text == null ? "" : text;
        while (row <= maxRows) {
            String toRender = trimStringToWidth(rest, maxWidth, size, false, row == maxRows);
            rest = rest.replace(toRender.replace("...", ""), "");
            renderPlainString(toRender, x, currentY, size, align, color);
            currentY += toRender.isEmpty() ? 0 : getHeight(toRender, size) + gap;
            row++;
        }
        return currentY - y;
    }

    public void drawString(String text, float x, float y, float size, int align, Color color) {
        renderPlainString(text, x, y, size, align, color);
    }

    public void drawString(String text, float x, float y, int align, Color color) {
        renderPlainString(text, x, y, size, align, color);
    }

    public void drawString(String text, float x, float y, int align, Color color, boolean shadow) {
        drawString(text, x, y, size, align, color, shadow);
    }

    public void drawString(String text, float x, float y, float size, int align, Color color, boolean shadow) {
        if (shadow) {
            renderPlainString(text, x + 0.5f, y + 0.5f, size, align, new Color(20, 20, 20, color.getAlpha()));
        }
        renderPlainString(text, x, y, size, align, color);
    }

    public void drawString(String text, float x, float y, float size, Color color, boolean shadow) {
        if (shadow) {
            renderPlainString(text, x + 0.5f, y + 0.5f, size, NVG_ALIGN_LEFT | NVG_ALIGN_TOP, new Color(20, 20, 20, color.getAlpha()));
        }
        renderPlainString(text, x, y, size, NVG_ALIGN_LEFT | NVG_ALIGN_TOP, color);
    }

    public void drawString(String text, float x, float y, float size, Color color) {
        renderPlainString(text, x, y, size, NVG_ALIGN_LEFT | NVG_ALIGN_TOP, color);
    }

    public void drawString(String text, float x, float y, Color color) {
        renderPlainString(text, x, y, size, NVG_ALIGN_LEFT | NVG_ALIGN_TOP, color);
    }

    public void drawTrimBlurString(String text, float x, float y, float maxWidth, int maxRows, float gap, float size, float radius, int align, Color color) {
        float currentY = y;
        int row = 1;
        String rest = text == null ? "" : text;
        while (row <= maxRows) {
            String toRender = trimStringToWidth(rest, maxWidth + 2f, size, false, row == maxRows);
            rest = rest.replace(toRender.replace("...", ""), "");
            renderBlurString(toRender, x, currentY, size, radius, align, color);
            currentY += toRender.isEmpty() ? 0 : getHeight(toRender, size) + gap;
            row++;
        }
    }

    public void drawBlurString(String text, float x, float y, float size, float radius, int align, Color color, boolean shadow) {
        if (shadow) {
            renderBlurString(text, x + 0.5f, y + 0.5f, size, radius, align, new Color(20, 20, 20, color.getAlpha()));
        }
        renderBlurString(text, x, y, size, radius, align, color);
    }

    private void queueText(String text, float x, float y, float size, int align, Color color, float blur) {
        if (text == null || text.isEmpty()) return;
        final String t = text;
        final float fx = x, fy = y, fsize = size, fblur = blur;
        final Color fc = color;
        final int[] argb = {fc.getRGB()};
        NanoVGQueue.nvg(() -> {
            long vg = NanoVGQueue.vg();
            nvgTextAlign(vg, align);
            nvgFontFaceId(vg, MusicFonts.id(vg, face));
            nvgFontSize(vg, fsize / 2f);
            nvgFontBlur(vg, fblur);
            fill(vg, fc);
            nvgText(vg, fx, fy, t);
            nvgFontBlur(vg, 0f);
        });
    }

    private void renderPlainString(String text, float x, float y, float size, int align, Color color) {
        queueText(text, x, y + 1f, size, align, color, 0f);
    }

    private void renderBlurString(String text, float x, float y, float size, float radius, int align, Color color) {
        queueText(text, x, y + 1f, size, align, color, radius);
    }

    public float getStringWidth(String text) {
        return getStringWidth(text, size);
    }

    public float getStringWidth(String text, float size) {
        if (text == null) return 0f;
        long vg = NanoVGQueue.vg();
        nvgFontFaceId(vg, MusicFonts.id(vg, face));
        nvgFontSize(vg, size / 2f);
        float[] bounds = new float[4];
        nvgTextBounds(vg, 0, 0, text, bounds);
        return bounds[2] - bounds[0];
    }

    public String trimStringToWidth(String text, float width, float size) {
        return this.trimStringToWidth(text, width, size, false, false);
    }

    public String trimStringToWidth(String text, float width) {
        return this.trimStringToWidth(text, width, size, false, false);
    }

    public String trimStringToWidth(String text, float width, boolean reverse) {
        return this.trimStringToWidth(text, width, size, reverse, false);
    }

    public String trimStringToWidth(String text, float width, float size, boolean reverse, boolean more) {
        if (text == null) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        int startIndex = reverse ? text.length() - 1 : 0;
        int step = reverse ? -1 : 1;

        String nextChar = "";
        for (int i = startIndex; i <= text.length() - 1 && i >= 0 && getStringWidth(builder + nextChar, size) <= width; i += step) {
            builder.append(text.charAt(i));
            nextChar = reverse ? (i == 0 ? "" : String.valueOf(text.charAt(i + step))) : (i == text.length() - 1 ? "" : String.valueOf(text.charAt(i + step)));
        }

        if (reverse) builder.reverse();
        String result = builder.toString();
        if (more && !text.equals(result)) {
            result = reverse ? "..." + result : result + "...";
        }
        return result;
    }
}
