package dev.elysia.client.gui.island;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 灵动岛 idle 状态条的数据与布局（移植自 Samsara DynamicIslandStatus）。
 *
 * 内容：品牌 · 用户名 · (ping to) 服务器 · fps，用 " · " 分隔。
 * 布局基于最终内容宽度，FPS 等变化只影响裁剪动画而不抖动。
 */
public final class DynamicIslandStatus {
   public static final float FONT_SIZE = 8;
   public static final float INSET = 9;
   public static final float RIGHT_INSET = 12.5f;
   public static final float ICON_SIZE = 10.5f;
   public static final float ICON_GAP = 3.5f;
   public static int FOREGROUND = 0xFFE4E1E6;
   /** Elysia 品牌色（原 Samsara 用薰衣草紫 0xFFBBC3FF）。 */
   public static final int ACCENT = 0xFF4A90D9;
   public static final int ONLINE = 0xFF80C810;
   public static final int PING_ORANGE = 0xFFC87D28;
   public static final int PING_RED = 0xFFCA3E2E;

   /** Rebuilds idle-bar text color for the global theme. */
   static void applyTheme() {
      FOREGROUND = cc.polyfrost.oneconfig.internal.assets.Theme.isBright()
            ? 0xFF1A1C1E
            : 0xFFE4E1E6;
   }

   // idle 状态栏组件开关（真正的设置在 DynamicIsland 模块里，由 syncSettings 同步）。
   // 品牌 "Elysia" 始终显示，不受这些开关影响。
   public static boolean statusUser = true;
   public static boolean statusServer = true;
   public static boolean statusPing = true;
   public static boolean statusFps = true;

   private final String username;
   private final String server;
   private final int ping;
   private final int fps;

   public DynamicIslandStatus(String username, String server, int ping, int fps) {
      this.username = username;
      this.server = server;
      this.ping = ping;
      this.fps = fps;
   }

   public String username() { return username; }
   public String server() { return server; }
   public int ping() { return ping; }
   public int fps() { return fps; }

   public enum Symbol { CHROME, USER, LINK, REFRESH, BED }

   public static final class Part {
      public final String text;
      public final Symbol icon;
      public final int color;
      public final float x, width;

      Part(String text, Symbol icon, int color, float x, float width) {
         this.text = text;
         this.icon = icon;
         this.color = color;
         this.x = x;
         this.width = width;
      }

      public String text() { return text; }
      public Symbol icon() { return icon; }
      public int color() { return color; }
      public float x() { return x; }
      public float width() { return width; }
   }

   public static final class Layout {
      public final List<Part> parts;
      public final float width;

      Layout(List<Part> parts, float width) {
         this.parts = parts;
         this.width = width;
      }

      public List<Part> parts() { return parts; }
      public float width() { return width; }
   }

   public boolean singleplayer() {
      return this.server == null;
   }

   public Layout layout(DynamicIslandState.TextWidth measure, float available) {
      List<Part> parts = new ArrayList<>();
      boolean sp = singleplayer();
      // 单人档没有 ping，「服务器」与「ping」共用 LINK 图标段。
      boolean showUser = statusUser;
      boolean showServer = statusServer;
      boolean showPing = statusPing && !sp;
      boolean showLink = showServer || showPing;
      boolean showFps = statusFps;

      float sepWidth = 2 + measure.measure("  ·  ", FONT_SIZE);
      float iconBlock = ICON_SIZE + ICON_GAP;
      String fpsText = Math.max(0, this.fps) + " fps";
      String connection = sp ? "Singleplayer" : this.server;

      // fixed = 除「用户名」「服务器地址」两个 label 以外的全部宽度（那两个走剩余预算截断）。
      // 只统计真正会画出来的段落，段落数变了宽度预算要跟着变。
      float fixed = INSET + RIGHT_INSET + iconBlock + measure.measure("Elysia", FONT_SIZE);
      if (showUser) fixed += sepWidth + iconBlock;
      if (showLink) {
         fixed += sepWidth + iconBlock;
         if (showPing) {
            fixed += showServer
                  ? measure.measure(pingText() + " to ", FONT_SIZE)
                  : measure.measure(pingText(), FONT_SIZE);
         }
      }
      if (showFps) fixed += sepWidth + iconBlock + measure.measure(fpsText, FONT_SIZE);

      // 只对真正超长的名字/地址截断，不因为外壳动画而变
      float remaining = Math.max(0, available - fixed);
      String user = "";
      if (showUser) {
         float userWidth = measure.measure(this.username, FONT_SIZE);
         float connectionWidth = showServer ? measure.measure(connection, FONT_SIZE) : 0;
         float userBudget = userWidth + connectionWidth <= remaining ? userWidth
               : Math.min(userWidth, Math.max(remaining - connectionWidth, remaining * .4f));
         user = DynamicIslandState.fit(this.username, FONT_SIZE, userBudget, measure);
      }
      if (showServer) {
         connection = DynamicIslandState.fit(connection, FONT_SIZE,
               Math.max(0, remaining - measure.measure(user, FONT_SIZE)), measure);
      }

      float x = INSET;
      x = icon(parts, Symbol.CHROME, ACCENT, x);
      x = label(parts, "Elysia", ACCENT, x, measure);
      if (showUser) {
         x = separator(parts, x, measure);
         x = icon(parts, Symbol.USER, FOREGROUND, x);
         x = label(parts, user, FOREGROUND, x, measure);
      }
      if (showLink) {
         x = separator(parts, x, measure);
         if (showPing) {
            x = icon(parts, Symbol.LINK, pingColor(), x);
            x = label(parts, pingText(), pingColor(), x, measure);
            if (showServer) x = label(parts, " to ", FOREGROUND, x, measure);
         } else {
            x = icon(parts, Symbol.LINK, FOREGROUND, x);
         }
         if (showServer) x = label(parts, connection, FOREGROUND, x, measure);
      }
      if (showFps) {
         x = separator(parts, x, measure);
         x = icon(parts, Symbol.REFRESH, FOREGROUND, x);
         x = label(parts, fpsText, FOREGROUND, x, measure);
      }
      return new Layout(Collections.unmodifiableList(parts), x + RIGHT_INSET);
   }

   private String pingText() {
      return this.ping < 0 ? "...ms" : this.ping + "ms";
   }

   private int pingColor() {
      return this.ping < 0 ? FOREGROUND : this.ping < 100 ? ONLINE
         : this.ping <= 400 ? PING_ORANGE : PING_RED;
   }

   private static float icon(List<Part> parts, Symbol icon, int color, float x) {
      parts.add(new Part("", icon, color, x, ICON_SIZE));
      return x + ICON_SIZE + ICON_GAP;
   }

   private static float label(List<Part> parts, String text, int color, float x,
                              DynamicIslandState.TextWidth measure) {
      float width = measure.measure(text, FONT_SIZE);
      parts.add(new Part(text, null, color, x, width));
      return x + width;
   }

   private static float separator(List<Part> parts, float x, DynamicIslandState.TextWidth measure) {
      return label(parts, "  ·  ", FOREGROUND, x + 1.25f, measure) + .75f;
   }
}
