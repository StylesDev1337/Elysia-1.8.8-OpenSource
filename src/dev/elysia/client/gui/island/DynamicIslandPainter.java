package dev.elysia.client.gui.island;

import dev.elysia.client.nvg.font.Font;

import static dev.elysia.client.gui.island.DynamicIslandState.*;

/**
 * 灵动岛绘制逻辑（移植自 Samsara DynamicIslandPainter）。
 *
 * 只通过 {@link Surface} 抽象绘制，与具体渲染后端（NanoVG / RenderUtil）解耦。
 * 品牌配色改为 Elysia 蓝主题。
 */
public final class DynamicIslandPainter {
   public static final int BACKGROUND = 0xF0141616;
   /** 有模糊背景时用的半透明底色（毛玻璃）。 */
   public static final int GLASS_BACKGROUND = 0xA8141616;
   public static final int TEXT = 0xFFFFFFFF;
   public static final int DETAIL = 0xFFFFFFFF;
   public static final int ENABLED = 0xFF55FF55;
   public static final int DISABLED = 0xFFFF5555;

   // Elysia 主题（原 Samsara 为 Opai 薰衣草紫 Palette）
   // ACCENT / HUD_PROGRESS 可由 HUD 设置界面调整（--accent），故非 final
   public static int ACCENT = 0xFF4A90D9;
   public static final int TOGGLE_OUTLINE = 0xFF3A3F4C;
   public static final int TOGGLE_TRACK = 0xFF36343B;
   public static final int KNOB = 0xFF858488;
   public static int HUD_PROGRESS = 0xFF4A90D9;

   public static final float SHADOW_EXTENT = 8;
   public static final float SHADOW_STEP = .25f;

   /** 渲染后端抽象：文字测量 + 基础图元。 */
   public interface Surface extends DynamicIslandState.TextWidth {
      void rounded(float x, float y, float width, float height, float radius, int color);
      void line(float x1, float y1, float x2, float y2, float stroke, int color);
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

   public static void paint(Surface surface, DynamicIslandState.Frame frame, float viewportWidth) {
      paintShell(surface, frame, viewportWidth);
      paintContent(surface, frame, viewportWidth);
   }

   public static void paintShell(Surface surface, DynamicIslandState.Frame frame, float viewportWidth) {
      float x = (viewportWidth - frame.width()) / 2;
      float radius = DynamicIslandState.radius(frame);
      float top = DynamicIslandState.top(frame);
      // 先糊背景，再压一层半透明底色；模糊不可用就退回不透明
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
            ? ACCENT : part.color(), frame.idleOpacity());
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
      boolean breaking = icon == Icon.BREAKING;
      int tile = multiplyOpacity(0xC8141616, opacity);
      int ink = multiplyOpacity(ACCENT, opacity);
      float tileSize = breaking ? 27 : 28;
      surface.rounded(x + 4, y + 5, tileSize, tileSize, 7, tile);
      if (breaking) {
         surface.symbol(DynamicIslandStatus.Symbol.BED, x + 10, y + 13.5f, 16, ink);
      } else if (icon == Icon.CLEANER) {
         // InvCleaner：扫把 —— 斜柄 + 刷头
         drawBroom(surface, x + 18, y + 19, 16, 1.9f, ink);
      } else if (icon == Icon.STEALER) {
         // ChestStealer：箱子 —— 箱体 + 盖子 + 锁扣
         drawChest(surface, x + 18, y + 19, 16, 1.8f, ink);
      } else {
         // Scaffold：等距方块
         drawCube(surface, x + 18, y + 19, 16, 1.8f, ink);
      }
      float textWidth = Math.max(0, contentWidth - SCAFFOLD_TEXT_X - SCAFFOLD_RIGHT_PADDING);
      if (breaking) {
         TextWidth measure = surface::measureBreaking;
         surface.breakingText(fit(row.title(), BREAKING_TITLE_FONT, textWidth, measure), x + SCAFFOLD_TEXT_X,
            y + 12, BREAKING_TITLE_FONT, ink);
         surface.breakingText(fit(row.detail(), BREAKING_DETAIL_FONT, textWidth, measure), x + SCAFFOLD_TEXT_X,
            y + 24, BREAKING_DETAIL_FONT, multiplyOpacity(TEXT, opacity));
      } else {
         surface.text(fit(row.title(), TITLE_FONT, textWidth, surface), x + SCAFFOLD_TEXT_X, y + 13,
            TITLE_FONT, ink);
         surface.text(fit(row.detail(), DETAIL_FONT, textWidth, surface), x + SCAFFOLD_TEXT_X, y + 25,
            DETAIL_FONT, multiplyOpacity(TEXT, opacity));
      }
      float barWidth = Math.max(0, width - 8);
      float barY = y + (breaking ? 35 : 37);
      float barHeight = breaking ? 7.5f : 8;
      surface.rounded(x + 4, barY, barWidth, barHeight, barHeight / 2,
         multiplyOpacity(breaking ? 0x7034343D : 0xFF343636, opacity));
      float filledWidth = barWidth * clamp(row.progress(), 0, 1);
      if (filledWidth > 0) {
         surface.rounded(x + 4, barY, filledWidth, barHeight, Math.min(barHeight / 2, filledWidth / 2),
            multiplyOpacity(HUD_PROGRESS, opacity));
      }
   }

   /** 扫把图标（InvCleaner）：斜柄 + 梯形刷头。 */
   private static void drawBroom(Surface surface, float cx, float cy, float size, float stroke, int color) {
      float h = size * 0.5f;
      // 柄：从右上到刷头中心
      surface.line(cx + h * 0.72f, cy - h, cx - h * 0.12f, cy + h * 0.18f, stroke, color);
      // 刷头：上窄下宽的梯形
      float headTop = cy + h * 0.18f;
      float headBottom = cy + h * 0.95f;
      surface.line(cx - h * 0.42f, headTop, cx + h * 0.18f, headTop, stroke, color);
      surface.line(cx - h * 0.42f, headTop, cx - h * 0.72f, headBottom, stroke, color);
      surface.line(cx + h * 0.18f, headTop, cx + h * 0.48f, headBottom, stroke, color);
      surface.line(cx - h * 0.72f, headBottom, cx + h * 0.48f, headBottom, stroke, color);
      // 刷毛纹理
      surface.line(cx - h * 0.24f, headBottom - h * 0.02f, cx - h * 0.24f, headBottom + h * 0.18f, stroke * 0.7f, color);
      surface.line(cx + h * 0.12f, headBottom - h * 0.02f, cx + h * 0.12f, headBottom + h * 0.18f, stroke * 0.7f, color);
   }

   /** 箱子图标（ChestStealer）：箱体 + 盖子 + 锁扣。 */
   private static void drawChest(Surface surface, float cx, float cy, float size, float stroke, int color) {
      float h = size * 0.5f;
      float left = cx - h * 0.82f;
      float right = cx + h * 0.82f;
      float top = cy - h * 0.72f;
      float lidBottom = cy - h * 0.12f;
      float bottom = cy + h * 0.88f;
      // 盖子
      surface.line(left, lidBottom, right, lidBottom, stroke, color);
      surface.line(left, top + h * 0.1f, left, lidBottom, stroke, color);
      surface.line(right, top + h * 0.1f, right, lidBottom, stroke, color);
      // 盖顶弧线（近似）
      surface.line(left, top + h * 0.1f, right, top + h * 0.1f, stroke, color);
      // 箱体
      surface.line(left, lidBottom, left, bottom, stroke, color);
      surface.line(right, lidBottom, right, bottom, stroke, color);
      surface.line(left, bottom, right, bottom, stroke, color);
      // 锁扣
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
         surface.rounded(x + 5, y + 10, 26, 16, 8, multiplyOpacity(mix(TOGGLE_OUTLINE, ACCENT, t), opacity));
         surface.rounded(x + 6, y + 11, 24, 14, 7, multiplyOpacity(mix(TOGGLE_TRACK, ACCENT, t), opacity));
         float knobSize = 8 + 3.5f * t;
         surface.rounded(x + 8.5f + 8.5f * t, y + 13.5f - 1.25f * t,
            knobSize, knobSize, knobSize / 2, multiplyOpacity(mix(KNOB, TEXT, t), opacity));
         return;
      }
      int tile = row.icon() == Icon.SUCCESS ? 0xC85F8F50
         : row.icon() == Icon.WARNING ? 0xC88F5050
         : 0xC8307593;
      surface.rounded(x + 7, y + 8, 24, 24, 7, multiplyOpacity(tile, opacity));
      int ink = multiplyOpacity(TEXT, opacity);
      if (row.icon() == Icon.SUCCESS) {
         surface.line(x + 13, y + 20, x + 18, y + 25, 2, ink);
         surface.line(x + 18, y + 25, x + 26, y + 14, 2, ink);
      } else if (row.icon() == Icon.WARNING) {
         surface.line(x + 19, y + 13, x + 19, y + 22, 2, ink);
         surface.rounded(x + 18, y + 25, 2, 2, 1, ink);
      } else {
         surface.line(x + 19, y + 16, x + 19, y + 26, 2, ink);
         surface.rounded(x + 18, y + 12, 2, 2, 1, ink);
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

   /** 逐通道颜色插值。 */
   private static int mix(int from, int to, float amount) {
      int result = 0;
      for (int shift = 0; shift <= 24; shift += 8) {
         int fromChannel = (from >>> shift) & 255;
         int toChannel = (to >>> shift) & 255;
         result |= Math.round(fromChannel + (toChannel - fromChannel) * amount) << shift;
      }
      return result;
   }

   /** 把 opacity 乘进颜色 alpha。 */
   private static int multiplyOpacity(int color, float opacity) {
      int a = Math.round(((color >>> 24) & 255) * Math.max(0f, Math.min(1f, opacity)));
      return (a << 24) | (color & 0xFFFFFF);
   }

   private static float clamp(float v, float min, float max) {
      return v < min ? min : v > max ? max : v;
   }
}
