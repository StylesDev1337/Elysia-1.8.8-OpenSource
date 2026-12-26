package dev.elysia.client.gui.island;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 灵动岛核心状态机（移植自 Samsara DynamicIslandState，Jon_awa 2025-05-09, MIT）。
 *
 * 纯 Java，无 MC / 渲染依赖：通过 {@link TextWidth} 回调测量文字宽度，
 * 输出 {@link Frame} 供 Painter 绘制。
 *
 * 动画：宽度 / 高度 / 位置各用一个解析式阻尼弹簧（Morph），
 * 任意帧率下表现一致，打断时保留速度。
 */
public final class DynamicIslandState {
   public static final float TOP = 15;
   public static final float IDLE_TOP = 21;
   public static final float IDLE_HEIGHT = 23;
   public static final float ROW_HEIGHT = 36;
   public static final float SCAFFOLD_HEIGHT = 54;
   public static final float BREAKING_HEIGHT = 48;
   public static final float BREAKING_TITLE_FONT = 9;
   public static final float BREAKING_DETAIL_FONT = 8;
   public static final float SCAFFOLD_TEXT_X = 36;
   public static final float SCAFFOLD_RIGHT_PADDING = 8;
   /** Scaffold BPS 波浪面板的左右内边距（无图标，文字贴边）。 */
   public static final float BPS_TEXT_X = 11;
   public static final float BPS_RIGHT_PADDING = 11;
   public static final float RADIUS = 8.5f;
   public static final float TITLE_FONT = 10;
   public static final float DETAIL_FONT = 9;
   public static final float NOTICE_TEXT_X = 36;
   public static final float NOTICE_RIGHT_PADDING = 5.5f;
   public static final int MAX_NOTICES = 3;
   public static final long FADE_MS = 200;
   public static final long TOGGLE_MS = 800;
   /** 进度面板存活窗口：足够长，避免 renderGameOverlay 某帧抖动导致 500ms 续命断裂而闪烁。 */
   public static final long PROGRESS_MS = 2500;
   /** 各进度面板的独立 key —— 不同模块互不覆盖。 */
   public static final String SCAFFOLD_KEY = "scaffold";
   public static final String STEALER_KEY = "chest-stealer";
   private static final double MORPH_DECAY = 8.7;
   private static final double MORPH_FREQUENCY = 8;

   private final List<Notice> notices = new ArrayList<>();
   private final Morph width = new Morph();
   private final Morph height = new Morph();
   private final Morph position = new Morph();
   private boolean wasIdle = true;
   private boolean wasPanel;

   public enum Icon { TOGGLE, SUCCESS, WARNING, INFO, SCAFFOLD, BREAKING, STEALER }

   /** 是否为进度面板类图标（统一高度 / 布局 / 存活策略）。 */
   public static boolean isProgress(Icon icon) {
      return icon == Icon.SCAFFOLD || icon == Icon.BREAKING
         || icon == Icon.STEALER;
   }

   /** 文字宽度测量回调（由渲染面实现）。 */
   public interface TextWidth {
      float measure(String text, float size);

      default float measureBreaking(String text, float size) {
         return measure(text, size);
      }
   }

   // Java 8 化：原 Samsara 版本为 record
   public static final class Row {
      public final String title, detail, status;
      public final Icon icon;
      public final boolean enabled;
      public final float toggle, progress, y, height, opacity;
      /** 预留参数（K 线已移除，始终为 null）。 */
      public final float[] candles;
      /** Scaffold BPS 面板专用：[count, bpsText, remainingText]；其余面板为 null。 */
      public final String[] extras;

      Row(String title, String detail, String status, Icon icon, boolean enabled,
          float toggle, float progress, float y, float height, float opacity, float[] candles,
          String[] extras) {
         this.title = title;
         this.detail = detail;
         this.status = status;
         this.icon = icon;
         this.enabled = enabled;
         this.toggle = toggle;
         this.progress = progress;
         this.y = y;
         this.height = height;
         this.opacity = opacity;
         this.candles = candles;
         this.extras = extras;
      }

      public String title() { return title; }
      public String detail() { return detail; }
      public String status() { return status; }
      public Icon icon() { return icon; }
      public boolean enabled() { return enabled; }
      public float toggle() { return toggle; }
      public float progress() { return progress; }
      public float y() { return y; }
      public float height() { return height; }
      public float opacity() { return opacity; }
      public float[] candles() { return candles; }
      public String[] extras() { return extras; }
   }

   public static final class Frame {
      public final float width, height, idleOpacity, contentWidth, top, radius;
      public final DynamicIslandStatus.Layout idle;
      public final List<Row> rows;

      Frame(float width, float height, float idleOpacity, DynamicIslandStatus.Layout idle,
            List<Row> rows, float contentWidth, float top, float radius) {
         this.width = width;
         this.height = height;
         this.idleOpacity = idleOpacity;
         this.idle = idle;
         this.rows = rows;
         this.contentWidth = contentWidth;
         this.top = top;
         this.radius = radius;
      }

      public float width() { return width; }
      public float height() { return height; }
      public float idleOpacity() { return idleOpacity; }
      public DynamicIslandStatus.Layout idle() { return idle; }
      public List<Row> rows() { return rows; }
      public float contentWidth() { return contentWidth; }
      public float top() { return top; }
      public float radius() { return radius; }
   }

   public static final class DetailLine {
      public final String prefix, status;
      public final float statusOffset;

      DetailLine(String prefix, String status, float statusOffset) {
         this.prefix = prefix;
         this.status = status;
         this.statusOffset = statusOffset;
      }

      public String prefix() { return prefix; }
      public String status() { return status; }
      public float statusOffset() { return statusOffset; }
   }

   public static final class Panel {
      public final float width, height, top, radius;

      public Panel(float width, float height, float top, float radius) {
         this.width = width;
         this.height = height;
         this.top = top;
         this.radius = radius;
      }

      public float width() { return width; }
      public float height() { return height; }
      public float top() { return top; }
      public float radius() { return radius; }
   }

   public void post(String key, String title, String detail, String status, Icon icon,
                    boolean enabled, long now, long duration) {
      post(key, title, detail, status, icon, enabled, 0, null, now, duration);
   }

   /** 进度面板（如 Scaffold BPS 波浪条），持续刷新不堆积。 */
   public void postScaffold(String detail, float progress, float[] candles, long now) {
      postScaffold(detail, progress, candles, null, now);
   }

   /** Scaffold BPS 波浪面板：extras = [剩余方块数, "X.X BPS", "NN% remaining"]。 */
   public void postScaffold(String detail, float progress, float[] candles, String[] extras, long now) {
      postProgress(SCAFFOLD_KEY, "BPS", detail, Icon.SCAFFOLD, progress, candles, extras, now);
   }

   /** 挖掘进度面板。 */
   public void postBreaking(String blockName, float progress, long now) {
      postProgress("bed-aura", "Breaking " + blockName,
         "Break Progress: " + (int) (clamp(progress, 0, 1) * 100) + "%", Icon.BREAKING, progress, null, now);
   }

   /** 箱子搬运进度面板（ChestStealer 专属）。 */
   public void postStealer(String detail, float progress, long now) {
      postProgress(STEALER_KEY, "Chest Stealer", detail, Icon.STEALER, progress, null, now);
   }

   /**
    * 进度面板统一入口。
    *
    * <p>刻意不在这里 removeIf 其它 key —— 每个模块有自己的 key，互不覆盖；
    * 之前共用 "scaffold" key 会被三个模块每帧互相顶掉，是该面板闪烁的主因。
    * 存活窗口用 PROGRESS_MS（2.5s）而非 500ms：模块每帧刷新会不断续命，
    * 即使偶发掉帧也不会让面板收起再弹出。
    *
    * @param candles 预留参数（K 线已移除，传 null）。
    */
   private void postProgress(String key, String title, String detail, Icon icon, float progress,
                             float[] candles, long now) {
      postProgress(key, title, detail, icon, progress, candles, null, now);
   }

   private void postProgress(String key, String title, String detail, Icon icon, float progress,
                             float[] candles, String[] extras, long now) {
      post(key, title, detail, "", icon, true, clamp(progress, 0, 1), candles, extras, now, PROGRESS_MS);
   }

   public void remove(String key) {
      this.notices.removeIf(item -> item.key.equals(key));
   }

   private void post(String key, String title, String detail, String status, Icon icon,
                     boolean enabled, float progress, float[] candles, long now, long duration) {
      post(key, title, detail, status, icon, enabled, progress, candles, null, now, duration);
   }

   private void post(String key, String title, String detail, String status, Icon icon,
                     boolean enabled, float progress, float[] candles, String[] extras,
                     long now, long duration) {
      this.notices.removeIf(item -> now >= item.expiresAt);
      Notice notice = this.notices.stream().filter(item -> item.key.equals(key)).findFirst().orElse(null);
      if (notice == null) {
         notice = new Notice(key, now);
         this.notices.add(notice);
      }
      notice.title = title;
      notice.detail = detail;
      notice.status = status;
      notice.icon = icon;
      notice.enabled = enabled;
      notice.progress = progress;
      notice.candles = candles;
      notice.extras = extras;
      notice.expiresAt = now + duration;
      notice.toggle.target(enabled ? 1 : 0, now);
      while (this.notices.size() > MAX_NOTICES) {
         this.notices.remove(0);
      }
   }

   public Frame frame(long now, float viewportWidth, DynamicIslandStatus status, TextWidth measure, boolean reducedMotion) {
      return frame(now, viewportWidth, status, measure, reducedMotion, null);
   }

   public Frame frame(long now, float viewportWidth, DynamicIslandStatus status, TextWidth measure,
                      boolean reducedMotion, Panel panel) {
      float available = Math.max(1, viewportWidth - 16);
      DynamicIslandStatus.Layout idle = status.layout(measure, available);
      float idleWidth = Math.min(available, idle.width());
      List<Row> rows = new ArrayList<>();
      float occupied = 0;
      float largestWidth = 0;
      this.notices.removeIf(notice -> now >= notice.expiresAt);
      for (Notice notice : this.notices) {
         if (panel != null) break;
         boolean progressPanel = isProgress(notice.icon);
         boolean bpsWave = notice.icon == Icon.SCAFFOLD && notice.extras != null && notice.extras.length >= 3;
         float fullHeight = notice.icon == Icon.BREAKING ? BREAKING_HEIGHT : progressPanel ? SCAFFOLD_HEIGHT : ROW_HEIGHT;
          rows.add(new Row(notice.title, notice.detail, notice.status, notice.icon, notice.enabled,
             reducedMotion ? (notice.enabled ? 1 : 0) : notice.toggle.value(now), notice.progress,
             occupied, fullHeight, 1, notice.candles, notice.extras));
         float textWidth = bpsWave
            ? Math.max(measure.measure("Blocks", TITLE_FONT) + measure.measure(notice.extras[0], 12f) + 12f,
               measure.measure(notice.extras[1], 10f) + 10f + measure.measure(notice.extras[2], 8f) + 6f)
            : notice.icon == Icon.BREAKING
            ? Math.max(measure.measureBreaking(notice.title, BREAKING_TITLE_FONT),
               measure.measureBreaking("Break Progress: 100%", BREAKING_DETAIL_FONT))
            : Math.max(measure.measure(notice.title, TITLE_FONT),
               measure.measure(notice.detail, DETAIL_FONT) + measure.measure(notice.status, DETAIL_FONT)
               + (notice.status.isEmpty() ? 0 : measure.measure("!", DETAIL_FONT)));
         float contentWidth = bpsWave
            ? BPS_TEXT_X + textWidth + BPS_RIGHT_PADDING
            : progressPanel
            ? SCAFFOLD_TEXT_X + textWidth + SCAFFOLD_RIGHT_PADDING
            : NOTICE_TEXT_X + textWidth + NOTICE_RIGHT_PADDING;
         // 进度面板的文字随百分比位数变化（9% → 10% → 100%）：每帧取当前宽度，
         // 让外层 Morph 弹簧平滑跟随。旧版用 Math.max 只增不减，宽度会永久卡在历史最大值。
         notice.contentWidth = progressPanel
            ? contentWidth
            : Math.max(notice.contentWidth, contentWidth);
         largestWidth = Math.max(largestWidth, Math.min(available, notice.contentWidth));
         occupied += fullHeight;
      }
      boolean isIdle = panel == null && rows.isEmpty();
      float targetWidth = panel != null ? Math.min(available, panel.width()) : isIdle ? idleWidth : largestWidth;
      float targetHeight = panel != null ? panel.height() : clamp(occupied, IDLE_HEIGHT, MAX_NOTICES * ROW_HEIGHT);
      double impulse = isIdle != this.wasIdle || (panel != null) != this.wasPanel ? (isIdle ? 5.5 : 7.25) : 0;
      float animatedWidth = clamp(this.width.value(targetWidth, now, reducedMotion, impulse), 1, available);
      float animatedHeight = Math.max(1, this.height.value(targetHeight, now, reducedMotion, impulse));
      boolean progressVisible = rows.stream().anyMatch(row -> isProgress(row.icon()));
      float top = this.position.value(panel != null ? panel.top() : progressVisible ? TOP : IDLE_TOP, now, reducedMotion, impulse);
      // 收缩回 idle 时把外壳揉成胶囊形
      float radius = isIdle ? animatedHeight / 2 : panel != null ? panel.radius() : RADIUS;
      this.wasIdle = isIdle;
      this.wasPanel = panel != null;
      return new Frame(animatedWidth, animatedHeight, isIdle ? 1 : 0, idle,
         Collections.unmodifiableList(rows), targetWidth, top, radius);
   }

   public static float radius(Frame frame) {
      return frame.radius;
   }

   public static float top(Frame frame) {
      return frame.top;
   }

   public void clear() {
      this.notices.clear();
      this.width.clear();
      this.height.clear();
      this.position.clear();
      this.wasIdle = true;
      this.wasPanel = false;
   }

   /** 解析式阻尼弹簧：任意帧率一致，打断时保留速度。 */
   private static final class Morph {
      private double current;
      private double target;
      private double velocity;
      private long sampled = -1;

      float value(float destination, long now, boolean reducedMotion, double impulse) {
         if (this.sampled < 0 || reducedMotion) {
            this.current = this.target = destination;
            this.velocity = 0;
         } else {
            double seconds = Math.max(0, now - this.sampled) / 1000.0;
            double displacement = this.current - this.target;
            double sineCoefficient = (this.velocity + MORPH_DECAY * displacement) / MORPH_FREQUENCY;
            double cosine = Math.cos(MORPH_FREQUENCY * seconds);
            double sine = Math.sin(MORPH_FREQUENCY * seconds);
            double decay = Math.exp(-MORPH_DECAY * seconds);
            double offset = displacement * cosine + sineCoefficient * sine;
            this.current = this.target + decay * offset;
            this.velocity = decay * (-MORPH_DECAY * offset
               + MORPH_FREQUENCY * (-displacement * sine + sineCoefficient * cosine));
            if (destination != this.target) {
               this.target = destination;
               if (Math.abs(this.velocity) < Math.max(.1, Math.abs(destination - this.current) * .1)) {
                  this.velocity = (destination - this.current) * impulse;
               }
            }
            if (Math.abs(this.current - this.target) < .01 && Math.abs(this.velocity) < .1) {
               this.current = this.target;
               this.velocity = 0;
            }
         }
         this.sampled = now;
         return (float) this.current;
      }

      void clear() {
         this.sampled = -1;
         this.current = this.target = this.velocity = 0;
      }
   }

   /** 超宽省略号截断。 */
   public static String fit(String text, float size, float width, TextWidth measure) {
      if (width <= 0) {
         return "";
      }
      if (measure.measure(text, size) <= width + .01f) {
         return text;
      }
      if (measure.measure("...", size) > width) {
         return "";
      }
      int end = text.length();
      while (end > 0 && measure.measure(text.substring(0, end) + "...", size) > width) {
         end = text.offsetByCodePoints(end, -1);
      }
      return text.substring(0, end) + "...";
   }

   /** detail 与 status 拼一行：status 优先保留，detail 截断。 */
   public static DetailLine detailLine(String detail, String status, float width, TextWidth measure) {
      String suffix = fit(status, DETAIL_FONT, width, measure);
      float remaining = Math.max(0, width - measure.measure(suffix, DETAIL_FONT));
      boolean truncated = measure.measure(detail, DETAIL_FONT) > remaining + .01f;
      float gap = truncated && !suffix.isEmpty() ? measure.measure(" ", DETAIL_FONT) : 0;
      String prefix = fit(detail, DETAIL_FONT, Math.max(0, remaining - gap), measure);
      if (!prefix.isEmpty() && gap > 0) {
         prefix += " ";
      }
      return new DetailLine(prefix, suffix, measure.measure(prefix, DETAIL_FONT));
   }

   private static float clamp(float v, float min, float max) {
      return v < min ? min : v > max ? max : v;
   }

    private static final class Notice {
      final String key;
      final Transition toggle;
      String title;
      String detail;
      String status;
      Icon icon;
      boolean enabled;
      float progress;
      float[] candles;
      String[] extras;
      float contentWidth;
      long expiresAt;

      Notice(String key, long now) {
         this.key = key;
         this.toggle = new Transition(now);
      }
   }

   private static final class Transition {
      float from;
      float to;
      long started;

      Transition(long now) {
         this.started = now;
      }

      void target(float destination, long now) {
         if (destination != this.to) {
            this.from = value(now);
            this.to = destination;
            this.started = now;
         }
      }

      float value(long now) {
         float progress = clamp((now - this.started) / (float) FADE_MS, 0, 1);
         float eased = this.to < this.from ? progress
            : progress >= 1 ? 1 : 1 - (float) Math.pow(2, -10 * progress);
         return this.from + (this.to - this.from) * eased;
      }
   }
}
