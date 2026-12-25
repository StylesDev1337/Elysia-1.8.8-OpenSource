package dev.elysia.client.gui.island;

import cc.polyfrost.oneconfig.renderer.font.Font;
import dev.elysia.client.module.impl.render.HUD;

import static dev.elysia.client.gui.island.DynamicIslandState.*;

/**
 * 灵动岛绘制逻辑（移植自 Samsara DynamicIslandPainter）。
 *
 * 只通过 {@link Surface} 抽象绘制，与具体渲染后端（NanoVG / RenderUtil）解耦。
 * 品牌配色改为 Elysia 蓝主题，颜色动态读取 DynamicIsland 模块设置，改完设置即时生效。
 */
public final class DynamicIslandPainter {
    public static int BACKGROUND = 0xF0141616;
    /** 有模糊背景时用的半透明底色（毛玻璃），低 alpha 让底层模糊更明显。 */
    public static int GLASS_BACKGROUND = 0x10141616;
    public static int TEXT = 0xFFFFFFFF;
    public static int DETAIL = 0xFFFFFFFF;
    public static final int ENABLED = 0xFF55FF55;
    public static final int DISABLED = 0xFFFF5555;

    public static int TOGGLE_OUTLINE = 0xFF3A3F4C;
    public static int TOGGLE_TRACK = 0xFF36343B;
    public static int KNOB = 0xFF858488;
    /** Breaking/progress track (dark) vs light-theme surface. */
    public static int TRACK_BG = 0xFF343636;
    public static int TRACK_BG_BREAKING = 0x7034343D;
    public static int MUTED_TEXT = 0xFFB8B8B8;
    public static int DIM_LINE = 0xFF3E3E3E;

    public static final float SHADOW_EXTENT = 8;
    public static final float SHADOW_STEP = .25f;

    static {
        applyTheme();
        cc.polyfrost.oneconfig.internal.assets.Theme.addListener(DynamicIslandPainter::applyTheme);
    }

    /** Rebuilds island shell colors for the global OneConfig theme. */
    public static void applyTheme() {
        if (cc.polyfrost.oneconfig.internal.assets.Theme.isBright()) {
            BACKGROUND = 0xF0F7F8FA;
            GLASS_BACKGROUND = 0x10F7F8FA;
            TEXT = 0xFF141618;
            DETAIL = 0xFF141618;
            TOGGLE_OUTLINE = 0xFFB8BEC8;
            TOGGLE_TRACK = 0xFFC8CDD6;
            KNOB = 0xFF5A5E66;
            TRACK_BG = 0xFFE2E5EA;
            TRACK_BG_BREAKING = 0x70D8DCE4;
            MUTED_TEXT = 0xFF5A5E66;
            DIM_LINE = 0xFFC8CDD6;
            DynamicIslandStatus.applyTheme();
        } else {
            BACKGROUND = 0xF0141616;
            GLASS_BACKGROUND = 0x10141616;
            TEXT = 0xFFFFFFFF;
            DETAIL = 0xFFFFFFFF;
            TOGGLE_OUTLINE = 0xFF3A3F4C;
            TOGGLE_TRACK = 0xFF36343B;
            KNOB = 0xFF858488;
            TRACK_BG = 0xFF343636;
            TRACK_BG_BREAKING = 0x7034343D;
            MUTED_TEXT = 0xFFB8B8B8;
            DIM_LINE = 0xFF3E3E3E;
            DynamicIslandStatus.applyTheme();
        }
    }

    /** 渲染后端抽象：文字测量 + 基础图元。 */
    public interface Surface extends DynamicIslandState.TextWidth {
        void rounded(float x, float y, float width, float height, float radius, int color);
        void line(float x1, float y1, float x2, float y2, float stroke, int color);
        /**
         * 正弦波浪线：起点 (startX, centerY)，向右 length px。
         * 默认实现逐段 line；支持单路径描边的后端（NanoVG）应覆写，
         * 避免折角与半透明接缝叠色。
         */
        default void wave(float startX, float centerY, float length,
                          float amp, float period, float stroke, int color) {
            if (length <= 0f) return;
            float step = 2f;
            float prevX = startX;
            float prevY = centerY;
            for (float d = step; d <= length; d += step) {
                float px = startX + d;
                float py = centerY - (float) Math.sin(d / period * Math.PI * 2f) * amp;
                line(prevX, prevY, px, py, stroke, color);
                prevX = px;
                prevY = py;
            }
            if (prevX < startX + length) {
                float py = centerY - (float) Math.sin(length / period * Math.PI * 2f) * amp;
                line(prevX, prevY, startX + length, py, stroke, color);
            }
        }
        void text(String text, float x, float centerY, float size, int color);
        /** 指定字体的文字重载；默认忽略字体，后端可覆写以支持等宽字体。 */
        default void text(String text, float x, float centerY, float size, int color, Font font) {
            text(text, x, centerY, size, color);
        }
        /** 指定字体的宽度测量重载；默认忽略字体，后端可覆写。 */
        default float measure(String text, float size, Font font) {
            return measure(text, size);
        }
        default void breakingText(String text, float x, float centerY, float size, int color) {
            text(text, x, centerY, size, color);
        }
        void shadow(float x, float y, float width, float height, float radius);
        void clip(float x, float y, float width, float height, Runnable content);
        void symbol(DynamicIslandStatus.Symbol symbol, float x, float y, float size, int color);

        /** 圆角背景模糊；不支持时返回 false，由调用方退回不透明底色。 */
        default boolean blur(float x, float y, float width, float height, float radius) {
            return false;
        }
    }

    private DynamicIslandPainter() { }

    // ============================================================
    //  动态主题色
    // ============================================================

    /** 当前主题强调色（动态读取 DynamicIsland 模块设置，改完即时生效）。 */
    public static int accent() {
        return HUD.accentColor();
    }

    /** 当前进度条填充色。跟随 accent。 */
    public static int progressColor() {
        return accent();
    }

    // ============================================================
    //  绘制入口
    // ============================================================

    public static void paint(Surface surface, DynamicIslandState.Frame frame, float viewportWidth) {
        paintShell(surface, frame, viewportWidth);
        paintContent(surface, frame, viewportWidth);
    }

    public static void paintShell(Surface surface, DynamicIslandState.Frame frame, float viewportWidth) {
        float x = (viewportWidth - frame.width()) / 2;
        float radius = DynamicIslandState.radius(frame);
        float top = DynamicIslandState.top(frame);
        boolean blurred = surface.blur(x, top, frame.width(), frame.height(), radius);
        surface.shadow(x, top, frame.width(), frame.height(), radius);
        surface.rounded(x, top, frame.width(), frame.height(), radius,
                blurred ? GLASS_BACKGROUND : BACKGROUND);
    }

    public static void paintContent(Surface surface, DynamicIslandState.Frame frame, float viewportWidth) {
        float x = (viewportWidth - frame.width()) / 2;
        float top = DynamicIslandState.top(frame);
        surface.clip(x + 2, top + 1, Math.max(0, frame.width() - 4), frame.height() - 2, () -> {
            if (frame.idleOpacity() > 0) {
                drawIdle(surface, frame, x);
            }
            for (Row row : frame.rows()) {
                if (row.opacity() <= 0 || row.height() <= 0) {
                    continue;
                }
                float y = top + row.y();
                surface.clip(x + 3, y, Math.max(0, frame.width() - 6), row.height(),
                        () -> drawRow(surface, row, x, y, frame.width(), Math.max(frame.width(), frame.contentWidth())));
            }
        });
    }

    private static void drawIdle(Surface surface, DynamicIslandState.Frame frame, float x) {
        float centerY = DynamicIslandState.top(frame) + IDLE_HEIGHT / 2;
        DynamicIslandStatus.Symbol previousIcon = null;
        for (DynamicIslandStatus.Part part : frame.idle().parts()) {
            int color = multiplyOpacity(part.icon() == DynamicIslandStatus.Symbol.CHROME || previousIcon == DynamicIslandStatus.Symbol.CHROME
                    ? accent() : part.color(), frame.idleOpacity());
            previousIcon = part.icon();
            if (part.icon() == null) {
                surface.text(part.text(), x + part.x(), centerY, DynamicIslandStatus.FONT_SIZE, color);
            } else {
                surface.symbol(part.icon(), x + part.x(), centerY - part.width() / 2, part.width(), color);
            }
        }
    }

    private static void drawRow(Surface surface, DynamicIslandState.Row row, float x, float y, float width, float contentWidth) {
        float opacity = row.opacity();
        if (isProgress(row.icon())) {
            drawProgressPanel(surface, row, x, y, width, contentWidth, opacity);
            return;
        }
        drawIcon(surface, row, x, y);
        float textX = x + NOTICE_TEXT_X;
        float textWidth = Math.max(0, contentWidth - NOTICE_TEXT_X - NOTICE_RIGHT_PADDING);
        surface.text(fit(row.title(), TITLE_FONT, textWidth, surface), textX, y + 13.5f,
                TITLE_FONT, multiplyOpacity(TEXT, opacity));
        float punctuationWidth = row.status().isEmpty() ? 0 : surface.measure("!", DETAIL_FONT);
        DetailLine line = detailLine(row.detail(), row.status(), Math.max(0, textWidth - punctuationWidth), surface);
        surface.text(line.prefix(), textX, y + 24.75f, DETAIL_FONT, multiplyOpacity(DETAIL, opacity));
        surface.text(line.status(), textX + line.statusOffset(), y + 24.75f, DETAIL_FONT,
                multiplyOpacity(row.enabled() ? ENABLED : DISABLED, opacity));
        if (!line.status().isEmpty()) {
            surface.text("!", textX + line.statusOffset() + surface.measure(line.status(), DETAIL_FONT),
                    y + 24.75f, DETAIL_FONT, multiplyOpacity(TEXT, opacity));
        }
    }

    private static void drawProgressPanel(Surface surface, Row row, float x, float y, float width, float contentWidth,
                                          float opacity) {
        Icon icon = row.icon();
        if (icon == Icon.SCAFFOLD && row.extras() != null && row.extras().length >= 3) {
            drawBpsWavePanel(surface, row, x, y, width, opacity);
            return;
        }
        boolean breaking = icon == Icon.BREAKING;
        int tile = multiplyOpacity(0xC8141616, opacity);
        int ink = multiplyOpacity(accent(), opacity);
        float tileSize = breaking ? 27 : 28;
        surface.rounded(x + 4, y + 5, tileSize, tileSize, 7, tile);
        if (breaking) {
            surface.symbol(DynamicIslandStatus.Symbol.BED, x + 10, y + 13.5f, 16, ink);
        } else if (icon == Icon.STEALER) {
            drawChest(surface, x + 18, y + 19, 16, 1.8f, accent());
        } else {
            drawCube(surface, x + 18, y + 19, 16, 1.8f, accent());
        }
        float textWidth = Math.max(0, contentWidth - SCAFFOLD_TEXT_X - SCAFFOLD_RIGHT_PADDING);
        if (breaking) {
            TextWidth measure = surface::measureBreaking;
            surface.breakingText(fit(row.title(), BREAKING_TITLE_FONT, textWidth, measure), x + SCAFFOLD_TEXT_X,
                    y + 12, BREAKING_TITLE_FONT, accent());
            surface.breakingText(fit(row.detail(), BREAKING_DETAIL_FONT, textWidth, measure), x + SCAFFOLD_TEXT_X,
                    y + 24, BREAKING_DETAIL_FONT, multiplyOpacity(TEXT, opacity));
        } else {
            surface.text(fit(row.title(), TITLE_FONT, textWidth, surface), x + SCAFFOLD_TEXT_X, y + 13,
                    TITLE_FONT, accent());
            surface.text(fit(row.detail(), DETAIL_FONT, textWidth, surface), x + SCAFFOLD_TEXT_X, y + 25,
                    DETAIL_FONT, multiplyOpacity(TEXT, opacity));
        }

        float barWidth = Math.max(0, width - 8);
        float barY = y + (breaking ? 35 : 37);
        float barHeight = breaking ? 7.5f : 8;
        surface.rounded(x + 4, barY, barWidth, barHeight, barHeight / 2,
                multiplyOpacity(breaking ? TRACK_BG_BREAKING : TRACK_BG, opacity));
        float filledWidth = barWidth * clamp(row.progress(), 0, 1);
        if (filledWidth > 0) {
            surface.rounded(x + 4, barY, filledWidth, barHeight, Math.min(barHeight / 2, filledWidth / 2),
                    multiplyOpacity(progressColor(), opacity));
        }
    }

    /**
     * Scaffold BPS 波浪面板：Blocks + 剩余方块数 / BPS + 剩余百分比 + 状态点 / 正弦波进度条。
     * extras = [剩余方块数, "X.X BPS", "NN% remaining"]，progress = 剩余比例。
     */
    private static void drawBpsWavePanel(Surface surface, Row row, float x, float y,
                                         float width, float opacity) {
        String[] extras = row.extras();
        float left = x + BPS_TEXT_X;
        float right = x + width - BPS_RIGHT_PADDING;
        float span = Math.max(0f, right - left);
        int ink = multiplyOpacity(TEXT, opacity);
        int muted = multiplyOpacity(MUTED_TEXT, opacity);

        // 第一行：Blocks / 剩余方块数
        surface.text("Blocks", left, y + 12, TITLE_FONT, ink);
        surface.text(extras[0], right - surface.measure(extras[0], 12f), y + 12, 12f, ink);

        // 第二行：BPS / 剩余百分比 / 右侧状态圆点
        surface.text(extras[1], left, y + 25, 10f, ink);
        float bpsWidth = surface.measure(extras[1], 10f);
        surface.text(extras[2], left + bpsWidth + 10f, y + 25, 8f, muted);
        surface.rounded(right - 3f, y + 24f, 3f, 3f, 1.5f, ink);

        // 底部正弦波进度条：暗色轨道 + 柔光 + 白色进度 + 末端圆点
        float waveY = y + 40f;
        float amp = 2.6f;
        float period = 22f;
        float stroke = 1.8f;
        drawWave(surface, left, waveY, span, amp, period, stroke,
                multiplyOpacity(DIM_LINE, opacity));
        float filled = span * clamp(row.progress(), 0, 1);
        if (filled > 0.5f) {
            // 柔光底层：同一条曲线加宽 + 低 alpha
            drawWave(surface, left, waveY, filled, amp, period, stroke * 2.8f,
                    multiplyOpacity(ink, 0.18f));
            drawWave(surface, left, waveY, filled, amp, period, stroke, ink);
            float endY = waveY - (float) Math.sin(filled / period * Math.PI * 2f) * amp;
            surface.rounded(left + filled - 4.6f, endY - 4.6f, 9.2f, 9.2f, 4.6f,
                    multiplyOpacity(ink, 0.16f));
            surface.rounded(left + filled - 1.8f, endY - 1.8f, 3.6f, 3.6f, 1.8f, ink);
        }
    }

    /** 正弦波浪线：委托给后端（NanoVG 后端走单路径平滑描边）。 */
    private static void drawWave(Surface surface, float startX, float centerY, float length,
                                 float amp, float period, float stroke, int color) {
        surface.wave(startX, centerY, length, amp, period, stroke, color);
    }

    /** 箱子图标（ChestStealer）：箱体 + 盖子 + 锁扣。 */
    private static void drawChest(Surface surface, float cx, float cy, float size, float stroke, int color) {
        float h = size * 0.5f;
        float left = cx - h * 0.82f;
        float right = cx + h * 0.82f;
        float top = cy - h * 0.72f;
        float lidBottom = cy - h * 0.12f;
        float bottom = cy + h * 0.88f;
        surface.line(left, lidBottom, right, lidBottom, stroke, color);
        surface.line(left, top + h * 0.1f, left, lidBottom, stroke, color);
        surface.line(right, top + h * 0.1f, right, lidBottom, stroke, color);
        surface.line(left, top + h * 0.1f, right, top + h * 0.1f, stroke, color);
        surface.line(left, lidBottom, left, bottom, stroke, color);
        surface.line(right, lidBottom, right, bottom, stroke, color);
        surface.line(left, bottom, right, bottom, stroke, color);
        surface.rounded(cx - h * 0.14f, cy - h * 0.18f, h * 0.28f, h * 0.5f, h * 0.06f, color);
    }

    /** 等距方块线框（进度面板图标）。 */
    private static void drawCube(Surface surface, float cx, float cy, float size, float stroke, int color) {
        float half = size * 0.5f;
        float top = cy - half;
        float bottom = cy + half;
        float left = cx - half * 0.9f;
        float right = cx + half * 0.9f;
        float shoulder = cy - half * 0.5f;
        float lower = cy + half * 0.5f;
        surface.line(cx, top, right, shoulder, stroke, color);
        surface.line(right, shoulder, cx, cy, stroke, color);
        surface.line(cx, cy, left, shoulder, stroke, color);
        surface.line(left, shoulder, cx, top, stroke, color);
        surface.line(left, shoulder, left, lower, stroke, color);
        surface.line(left, lower, cx, bottom, stroke, color);
        surface.line(cx, bottom, right, lower, stroke, color);
        surface.line(right, lower, right, shoulder, stroke, color);
        surface.line(cx, cy, cx, bottom, stroke, color);
    }

    private static void drawIcon(Surface surface, Row row, float x, float y) {
        float opacity = row.opacity();
        if (row.icon() == Icon.TOGGLE) {
            float t = row.toggle();
            surface.rounded(x + 5, y + 10, 26, 16, 8, multiplyOpacity(mix(TOGGLE_OUTLINE, accent(), t), opacity));
            surface.rounded(x + 6, y + 11, 24, 14, 7, multiplyOpacity(mix(TOGGLE_TRACK, accent(), t), opacity));
            float knobSize = 8 + 3.5f * t;
            surface.rounded(x + 8.5f + 8.5f * t, y + 13.5f - 1.25f * t,
                    knobSize, knobSize, knobSize / 2, multiplyOpacity(mix(KNOB, TEXT, t), opacity));
            return;
        }
        int tile = row.icon() == Icon.SUCCESS ? 0xC85F8F50
                : row.icon() == Icon.WARNING ? 0xC88F5050
                : 0xC8307593;
        surface.rounded(x + 7, y + 8, 24, 24, 7, multiplyOpacity(tile, opacity));
        if (row.icon() == Icon.SUCCESS) {
            surface.line(x + 13, y + 20, x + 18, y + 25, 2, accent());
            surface.line(x + 18, y + 25, x + 26, y + 14, 2, accent());
        } else if (row.icon() == Icon.WARNING) {
            surface.line(x + 19, y + 13, x + 19, y + 22, 2, accent());
            surface.rounded(x + 18, y + 25, 2, 2, 1, accent());
        } else {
            surface.line(x + 19, y + 16, x + 19, y + 26, 2, accent());
            surface.rounded(x + 18, y + 12, 2, 2, 1, accent());
        }
    }

    public static float shadowCoverage(float distance) {
        float normalized = Math.max(0, distance) / 2.8f;
        return .5f * (float) Math.exp(-.78f * normalized - .5f * normalized * normalized);
    }

    /** 分层阴影：每层 alpha 由覆盖率差分得到，叠出平滑衰减。 */
    public static int shadowLayer(float spread) {
        float previous = shadowCoverage(spread + SHADOW_STEP);
        float desired = shadowCoverage(spread);
        return Math.round(255 * (desired - previous) / (1 - previous)) << 24;
    }

    private static int mix(int from, int to, float amount) {
        int result = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            int fromChannel = (from >>> shift) & 255;
            int toChannel = (to >>> shift) & 255;
            result |= Math.round(fromChannel + (toChannel - fromChannel) * amount) << shift;
        }
        return result;
    }

    private static int multiplyOpacity(int color, float opacity) {
        int a = Math.round(((color >>> 24) & 255) * Math.max(0f, Math.min(1f, opacity)));
        return (a << 24) | (color & 0xFFFFFF);
    }

    private static float clamp(float v, float min, float max) {
        return v < min ? min : v > max ? max : v;
    }
}