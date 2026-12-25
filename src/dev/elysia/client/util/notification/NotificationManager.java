package dev.elysia.client.util.notification;

import cc.polyfrost.oneconfig.renderer.font.Font;
import cc.polyfrost.oneconfig.renderer.font.Fonts;
import dev.elysia.client.event.Event;
import dev.elysia.client.event.Priority;
import dev.elysia.client.event.events.Render2DEvent;
import dev.elysia.client.nvg.NanoVGQueue;
import dev.elysia.client.nvg.render.BlurRenderer;
import dev.elysia.client.nvg.render.RenderUtil;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Elysia 通知系统（右下角堆叠）。
 * 圆角胶囊 + blur + 10% 黑底 + drop shadow + 左侧类型色条 + 标题/描述。
 */
public final class NotificationManager {

    public static final NotificationManager INSTANCE = new NotificationManager();

    private static final Minecraft mc = Minecraft.getMinecraft();

    // ---- 布局 ----
    private static final float PAD_Y = 7f;       // 上下留白
    private static final float RADIUS = 10f;
    private static final float GAP = 5f;
    private static final float MARGIN_RIGHT = 8f;
    private static final float MARGIN_BOTTOM = 8f;
    private static final float TEXT_PAD_LEFT = 14f;
    private static final float TEXT_PAD_RIGHT = 12f;

    private static final float TITLE_SIZE = 10f;
    private static final float MSG_SIZE = 8.5f;
    private static final float MSG_GAP = 2f;

    private static final Font FONT_TITLE = Fonts.SPACE_GROTESK_BOLD;
    private static final Font FONT_MSG = Fonts.SPACE_GROTESK_MEDIUM;

    private static final int MAX_VISIBLE = 6;

    /** 全局开关，由 NotificationsModule 同步。 */
    public volatile boolean enabled = true;
    /** > 0 时覆盖所有通知的停留时长（毫秒），由 NotificationsModule 同步。 */
    public volatile float durationOverride = 0f;

    private final List<Notification> active = new ArrayList<>();
    private final List<Notification> queue = new ArrayList<>();

    private NotificationManager() {}

    // ============================================================
    //  API
    // ============================================================

    /** 与 OneConfig Notifications 对齐的发送接口（标题 + 描述）。 */
    public void sendInfo(String title, String message, float ms) {
        notify(title, message, Notification.Type.INFO, (long) ms);
    }

    public void sendSuccess(String title, String message, float ms) {
        notify(title, message, Notification.Type.SUCCESS, (long) ms);
    }

    public void sendWarn(String title, String message, float ms) {
        notify(title, message, Notification.Type.WARNING, (long) ms);
    }

    public void sendDisable(String title, String message, float ms) {
        notify(title, message, Notification.Type.ERROR, (long) ms);
    }

    public void sendError(String title, String message, float ms) {
        notify(title, message, Notification.Type.ERROR, (long) ms);
    }

    public void notify(String title, Notification.Type type, long durationMs) {
        notify(title, "", type, durationMs);
    }

    public synchronized void notify(String title, String message, Notification.Type type, long durationMs) {
        if (!enabled) return;
        long duration = durationOverride > 0f ? (long) durationOverride : durationMs;
        queue.add(new Notification(title, message, type, duration));
    }

    public void info(String title)    { notify(title, Notification.Type.INFO, 4000L); }
    public void success(String title) { notify(title, Notification.Type.SUCCESS, 3500L); }
    public void warn(String title)    { notify(title, Notification.Type.WARNING, 4500L); }
    public void error(String title)   { notify(title, Notification.Type.ERROR, 5000L); }

    public synchronized void clear() {
        active.clear();
        queue.clear();
    }

    // ============================================================
    //  渲染
    // ============================================================

    @Event(Priority.HIGH)
    public void onRender2D(Render2DEvent e) {
        if (!enabled) {
            clear();
            return;
        }
        if (mc.thePlayer == null) return;

        long now = System.currentTimeMillis();

        while (active.size() < MAX_VISIBLE && !queue.isEmpty()) {
            Notification n = queue.remove(0);
            n.slide.reset(0f);
            n.alpha.reset(0f);
            active.add(n);
        }
        if (active.isEmpty()) return;

        float screenW = e.getSr().getScaledWidth();
        float screenH = e.getSr().getScaledHeight();

        // 最新一条贴右下角，旧通知依次向上堆叠
        float currentBottom = screenH - MARGIN_BOTTOM;
        for (int i = 0; i < active.size(); i++) {
            Notification n = active.get(i);

            float w = measureWidth(n);
            float h = measureHeight(n);

            boolean expired = n.isExpired(now);
            n.slide.update(expired ? 0f : 1f);
            n.alpha.update(expired ? 0f : 1f);

            float slide = n.slide.get();
            float alpha = n.alpha.get();

            float x = screenW - MARGIN_RIGHT - w + (1f - slide) * (w + 20f);
            float y = currentBottom - h;

            if (slide > 0.01f && alpha > 0.01f) {
                renderOne(n, x, y, w, h, alpha);
            }

            if (!expired || slide > 0.01f) {
                currentBottom -= (h + GAP) * Math.max(0f, slide);
            }
        }

        Iterator<Notification> it = active.iterator();
        while (it.hasNext()) {
            Notification n = it.next();
            if (n.isExpired(now) && n.slide.get() <= 0.01f) {
                it.remove();
            }
        }
    }

    // ============================================================
    //  单条
    // ============================================================

    private void renderOne(Notification n, float x, float y, float w, float h,
                           float alpha) {
        final int bg = RenderUtil.withAlpha(0x1A000000, alpha);      // 10% 黑
        final int shadow = RenderUtil.withAlpha(0x40000000, alpha);  // drop shadow 替代白色描边
        final int accent = RenderUtil.withAlpha(n.accentColor(), alpha);
        final int titleCol = RenderUtil.withAlpha(0xFFFFFFFF, alpha);

        // 1) drop shadow（NanoVG 绘制在矩形外侧；GL 队列的 blur 先于 NVG 帧执行，不会盖住卡片）
        RenderUtil.drawDropShadow(x, y, w, h, 3f, 1.5f, RADIUS, shadow);

        // 2) blur + 10% 黑底（GL 队列）
        if (BlurRenderer.isAvailable()) {
            NanoVGQueue.gl(() -> BlurRenderer.render(x, y, w, h, RADIUS));
        }
        RenderUtil.drawRoundedRect(x, y, w, h, RADIUS, bg);

        // 3) 左侧竖条
        float barW = 2.5f;
        RenderUtil.drawRoundedRect(x + 5f, y + 5f, barW, h - 10f, barW / 2f, accent);

        // 4) 标题（+ 可选描述行）
        float textMaxW = w - TEXT_PAD_LEFT - TEXT_PAD_RIGHT;
        float titleH = RenderUtil.getTextHeight(TITLE_SIZE, FONT_TITLE);
        boolean hasMsg = !n.message.isEmpty();
        float titleY = hasMsg
                ? y + PAD_Y
                : y + (h - titleH) / 2f;

        RenderUtil.drawString(
                truncate(n.title, TITLE_SIZE, FONT_TITLE, textMaxW),
                x + TEXT_PAD_LEFT, titleY, titleCol, TITLE_SIZE, FONT_TITLE, false);

        if (hasMsg) {
            float msgY = y + PAD_Y + titleH + MSG_GAP;
            int msgCol = RenderUtil.withAlpha(0xFFB8B8B8, alpha);
            RenderUtil.drawString(
                    truncate(n.message, MSG_SIZE, FONT_MSG, textMaxW),
                    x + TEXT_PAD_LEFT, msgY, msgCol, MSG_SIZE, FONT_MSG, false);
        }
    }

    // ============================================================
    //  尺寸 & 截断
    // ============================================================

    private static float measureWidth(Notification n) {
        float titleW = RenderUtil.getStringWidth(n.title, TITLE_SIZE, FONT_TITLE);
        float msgW = n.message.isEmpty() ? 0f
                : RenderUtil.getStringWidth(n.message, MSG_SIZE, FONT_MSG);
        return Math.max(100f, TEXT_PAD_LEFT + Math.max(titleW, msgW) + TEXT_PAD_RIGHT);
    }

    private static float measureHeight(Notification n) {
        float h = PAD_Y * 2f + RenderUtil.getTextHeight(TITLE_SIZE, FONT_TITLE);
        if (!n.message.isEmpty()) {
            h += MSG_GAP + RenderUtil.getTextHeight(MSG_SIZE, FONT_MSG);
        }
        return Math.max(24f, h);
    }

    private static String truncate(String s, float size, Font font, float maxW) {
        if (s == null || s.isEmpty() || maxW <= 0f) return s == null ? "" : s;
        if (RenderUtil.getStringWidth(s, size, font) <= maxW) return s;
        String ell = "...";
        int end = s.length();
        while (end > 0 && RenderUtil.getStringWidth(s.substring(0, end) + ell, size, font) > maxW) {
            end--;
        }
        return end <= 0 ? ell : s.substring(0, end) + ell;
    }
}