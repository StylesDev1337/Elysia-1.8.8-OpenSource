
package dev.elysia.client.gui.island.panels;

import cc.polyfrost.oneconfig.libs.universal.UResolution;
import dev.elysia.client.event.Event;
import dev.elysia.client.event.PacketType;
import dev.elysia.client.event.events.PacketEvent;
import dev.elysia.client.gui.island.DynamicIslandPainter;
import dev.elysia.client.gui.island.DynamicIslandState;
import cc.polyfrost.oneconfig.renderer.font.Font;
import cc.polyfrost.oneconfig.renderer.font.Fonts;
import dev.elysia.client.nvg.render.RenderUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.network.play.server.S45PacketTitle;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Title / Subtitle 的「灵动岛面板」——把原版屏幕中上方的大标题接进灵动岛。
 *
 * <p>拦截 {@link S45PacketTitle}：取消原版 {@code GuiIngame.displayTitle} 的绘制，
 * 改为让灵动岛外壳 morph 成一块横向宽面板，居中显示 title / subtitle。
 *
 * <p>分层（同 TabIslandPanel / ChestIslandPanel）：
 * <ul>
 *   <li>NanoVG 帧内：外壳 / 面板底色 / title / subtitle；</li>
 *   <li>无需 GL 层，纯 NanoVG。</li>
 * </ul>
 *
 * <p>颜色：title / subtitle 保留原版 {@code §} 颜色码（§0-§f），经 {@link #VANILLA_COLORS}
 * 映射为 NanoVG 的 0xAARRGGBB 颜色后分段绘制。§r 复位到默认色；§k 以随机字符近似原版乱码；
 * §l / §m / §n / §o（粗体 / 删除线 / 下划线 / 斜体）因 NanoVG 字体渲染不支持变体，按纯文本显示。
 */
public final class TitleIslandPanel {

    private static final Minecraft mc = Minecraft.getMinecraft();

    /** 是否启用「Title 接入灵动岛」。 */
    public static boolean titleIslandEnabled = true;

    // ---- 布局常量（逻辑像素）----
    private static final float PAD_X = 16f;
    private static final float PAD_TOP = 10f;
    private static final float PAD_BOTTOM = 12f;
    private static final float TITLE_SIZE = 18f;
    private static final float SUBTITLE_SIZE = 11f;
    private static final float TITLE_SUB_GAP = 4f;
    private static final float MIN_WIDTH = 160f;
    private static final float MAX_WIDTH = 360f;
    private static final float RADIUS = 12f;

    private static final Font FONT_TITLE = Fonts.SPACE_GROTESK_BOLD;
    private static final Font FONT_SUB = Fonts.SPACE_GROTESK_MEDIUM;

    // ---- 配色 ----
    private static int COL_TITLE = 0xFFFFFFFF;
    private static int COL_SUB = 0xFFB0B8C8;

    static {
        applyTheme();
        cc.polyfrost.oneconfig.internal.assets.Theme.addListener(TitleIslandPanel::applyTheme);
    }

    static void applyTheme() {
        boolean bright = cc.polyfrost.oneconfig.internal.assets.Theme.isBright();
        COL_TITLE = bright ? 0xFF141618 : 0xFFFFFFFF;
        COL_SUB = bright ? 0xFF4A5060 : 0xFFB0B8C8;
    }

    // ---- 原版颜色映射（§0-§f → NanoVG 颜色）----
    /**
     * 原版 1.8.8 的 16 个颜色码（§0-§f）到 NanoVG 颜色的映射表。
     *
     * <p>打包格式与 {@code COL_*} 常量一致：{@code 0xAARRGGBB}，alpha 固定 {@code 0xFF}（不透明），
     * 可直接传给 {@code surface.text(...)}。数组下标即颜色码值：0x0-0x9 对应 §0-§9，0xa-0xf 对应 §a-§f。
     *
     * <p>注意原版 {@code GOLD(§6)} 与 {@code YELLOW(§e)} 同为 {@code FFFF55}，
     * {@code GRAY(§7)} 与 {@code WHITE(§f)} 同为 {@code FFFFFF}，此处忠实保留。
     */
    public static final int[] VANILLA_COLORS = {
            0xFF000000, // §0 black        黑
            0xFF0000AA, // §1 dark_blue    深蓝
            0xFF00AA00, // §2 dark_green   深绿
            0xFF00AAAA, // §3 dark_aqua    深青
            0xFFAA0000, // §4 dark_red     深红
            0xFFAA00AA, // §5 dark_purple  深紫
            0xFFFF55FF, // §6 gold         金
            0xFFFFFFFF, // §7 gray         灰
            0xFF555555, // §8 dark_gray    深灰
            0xFF5555FF, // §9 blue         蓝
            0xFF55FF55, // §a green        绿
            0xFF55FFFF, // §b aqua         青
            0xFFFF5555, // §c red          红
            0xFFFF55FF, // §d light_purple 浅紫
            0xFFFF55FF, // §e yellow       黄
            0xFFFFFFFF  // §f white        白
    };

    /** 原版 §k 随机字符集（近似）。 */
    private static final String RANDOM_CHARS = "0123456789abcdefghijklmnopqrstuvwxyz";
    private static final Random RANDOM = new Random();

    /** 当前活跃视图（一帧快照），由 render() 内现场采样后使用。 */
    private static volatile IslandView activeView;

    public static void setActiveView(IslandView view) { activeView = view; }
    public static IslandView activeView() { return activeView; }

    private TitleIslandPanel() { }

    public static TitleIslandPanel instance() { return Holder.INSTANCE; }

    private static final class Holder {
        private static final TitleIslandPanel INSTANCE = new TitleIslandPanel();
    }

    // ============================================================
    //  数据模型
    // ============================================================

    /** 一段带颜色的显示文本（已去除 § 码；§k 段已随机化）。 */
    private static final class Segment {
        final String text;
        final int color;

        Segment(String text, int color) {
            this.text = text;
            this.color = color;
        }
    }

    /** 一帧的 title 面板快照 + 布局。title / subtitle 为含 § 码的原始文本。 */
    public static final class IslandView {
        public final String title;
        public final String subtitle;
        /** 按 § 码解析后的分段（用于测量与着色绘制）。 */
        public final List<Segment> titleSegments;
        public final List<Segment> subtitleSegments;
        public final float width;
        public final float height;
        /** 剩余显示时间（毫秒），<= 0 表示消失。 */
        public final long remainingMs;
        public final long totalMs;

        IslandView(String title, String subtitle,
                   List<Segment> titleSegments, List<Segment> subtitleSegments,
                   float width, float height, long remainingMs, long totalMs) {
            this.title = title;
            this.subtitle = subtitle;
            this.titleSegments = titleSegments;
            this.subtitleSegments = subtitleSegments;
            this.width = width;
            this.height = height;
            this.remainingMs = remainingMs;
            this.totalMs = totalMs;
        }

        public DynamicIslandState.Panel panel() {
            return new DynamicIslandState.Panel(width, height,
                    DynamicIslandState.IDLE_TOP, DynamicIslandState.RADIUS);
        }
    }

    // ============================================================
    //  状态
    // ============================================================

    private String title = "";
    private String subtitle = "";
    private long shownAt = 0L;
    private long durationMs = 0L;
    /** S45PacketTitle 的显示时长（fadeIn/stay/fadeOut）累计，默认 3000ms。 */
    private static final long DEFAULT_DURATION = 3000L;

    // ============================================================
    //  事件：拦截 S45PacketTitle
    // ============================================================

    @Event
    public void onPacket(PacketEvent e) {
        if (!titleIslandEnabled) return;
        if (e.getType() != PacketType.RECEIVE) return;
        if (mc.thePlayer == null || mc.theWorld == null) return;
        if (!(e.getPacket() instanceof S45PacketTitle)) return;

        S45PacketTitle packet = (S45PacketTitle) e.getPacket();
        S45PacketTitle.Type type = packet.getType();
        if (type == null) return;

        switch (type) {
            case TITLE:
                // getFormattedText() 保留 § 颜色码（1.8.8 ChatComponentText 直接返回原始文本）
                title = packet.getMessage() != null
                        ? packet.getMessage().getFormattedText() : "";
                shownAt = System.currentTimeMillis();
                durationMs = computeDuration();
                e.setCancelled(true);
                break;
            case SUBTITLE:
                subtitle = packet.getMessage() != null
                        ? packet.getMessage().getFormattedText() : "";
                shownAt = System.currentTimeMillis();
                e.setCancelled(true);
                break;
            case TIMES:
                pendingFadeIn = packet.getFadeInTime();
                pendingStay = packet.getDisplayTime();
                pendingFadeOut = packet.getFadeOutTime();
                e.setCancelled(true);
                break;
            case CLEAR:
            case RESET:
                title = "";
                subtitle = "";
                durationMs = 0L;
                e.setCancelled(true);
                break;
        }
    }

    private int pendingFadeIn = -1, pendingStay = -1, pendingFadeOut = -1;

    private long computeDuration() {
        int fadeIn = pendingFadeIn >= 0 ? pendingFadeIn : 10;
        int stay = pendingStay >= 0 ? pendingStay : 70;
        int fadeOut = pendingFadeOut >= 0 ? pendingFadeOut : 20;
        pendingFadeIn = pendingStay = pendingFadeOut = -1;
        long total = (fadeIn + stay + fadeOut) * 50L;
        return Math.max(1000L, Math.min(total, 10000L));
    }

    // ============================================================
    //  原版颜色码解析
    // ============================================================

    /** 把 §0-§f 颜色码映射为 {@link #VANILLA_COLORS} 下标；非颜色码返回 -1。 */
    private static int colorIndex(char code) {
        if (code >= '0' && code <= '9') return code - '0';
        if (code >= 'a' && code <= 'f') return code - 'a' + 10;
        return -1;
    }

    /**
     * 把含 § 码的原始文本拆成带颜色分段。
     *
     * @param raw          含 § 码的原始文本
     * @param defaultColor 无颜色码 / §r 复位后的默认色
     */
    private static List<Segment> parseSegments(String raw, int defaultColor) {
        List<Segment> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return out;
        StringBuilder buf = new StringBuilder();
        int curColor = defaultColor;
        boolean curRandom = false;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '§' && i + 1 < raw.length()) {
                char code = Character.toLowerCase(raw.charAt(i + 1));
                int idx = colorIndex(code);
                if (idx >= 0) {
                    flush(out, buf, curColor, curRandom);
                    curColor = VANILLA_COLORS[idx];
                    curRandom = false;
                    i++;
                    continue;
                }
                if (code == 'r') {
                    flush(out, buf, curColor, curRandom);
                    curColor = defaultColor;
                    curRandom = false;
                    i++;
                } else if (code == 'k') {
                    flush(out, buf, curColor, curRandom);
                    curRandom = true;
                    i++;
                } else if (code == 'l' || code == 'o' || code == 'n' || code == 'm') {
                    // 粗体 / 斜体 / 下划线 / 删除线：字体渲染不支持变体，按纯文本显示
                    flush(out, buf, curColor, curRandom);
                    curRandom = false;
                    i++;
                } else {
                    buf.append(c);
                }
            } else {
                buf.append(c);
            }
        }
        flush(out, buf, curColor, curRandom);
        return out;
    }

    private static void flush(List<Segment> out, StringBuilder buf, int color, boolean random) {
        if (buf.length() == 0) return;
        String s = buf.toString();
        if (random) s = randomize(s);
        out.add(new Segment(s, color));
        buf.setLength(0);
    }

    private static String randomize(String s) {
        char[] ch = s.toCharArray();
        for (int i = 0; i < ch.length; i++) {
            if (ch[i] != ' ') {
                ch[i] = RANDOM_CHARS.charAt(RANDOM.nextInt(RANDOM_CHARS.length()));
            }
        }
        return new String(ch);
    }

    /** 分段总宽度（不含 § 码）。 */
    private static float segmentsWidth(List<Segment> segs, float size, Font font) {
        float w = 0f;
        for (Segment s : segs) w += widthOf(s.text, size, font);
        return w;
    }

    // ============================================================
    //  采样
    // ============================================================

    /** 当前是否应展示 Title 面板。 */
    public static boolean shouldShow() {
        if (!titleIslandEnabled) return false;
        if (mc.thePlayer == null || mc.theWorld == null) return false;
        IslandView v = activeView;
        return v != null && v.remainingMs > 0 && (!v.title.isEmpty() || !v.subtitle.isEmpty());
    }

    /** 现场采样：算矩形 + 剩余时间。shouldShow() 为 false 时返回 null。 */
    public IslandView sample(float viewportWidth) {
        if (title.isEmpty() && subtitle.isEmpty()) {
            activeView = null;
            return null;
        }
        long now = System.currentTimeMillis();
        long elapsed = now - shownAt;
        long remaining = durationMs - elapsed;
        if (remaining <= 0) {
            title = "";
            subtitle = "";
            activeView = null;
            return null;
        }

        List<Segment> titleSegs = parseSegments(title, COL_TITLE);
        List<Segment> subSegs = parseSegments(subtitle, COL_SUB);
        float maxContent = Math.max(segmentsWidth(titleSegs, TITLE_SIZE, FONT_TITLE),
                segmentsWidth(subSegs, SUBTITLE_SIZE, FONT_SUB));
        float width = Math.max(MIN_WIDTH, Math.min(MAX_WIDTH, maxContent + PAD_X * 2f));
        float height = PAD_TOP + TITLE_SIZE + (subtitle.isEmpty() ? 0f : TITLE_SUB_GAP + SUBTITLE_SIZE) + PAD_BOTTOM;

        IslandView v = new IslandView(title, subtitle, titleSegs, subSegs, width, height, remaining, durationMs);
        activeView = v;
        return v;
    }

    private static float widthOf(String s, float size, Font font) {
        if (s == null || s.isEmpty()) return 0f;
        try {
            return RenderUtil.getStringWidth(s, size, font);
        } catch (Throwable t) {
            return s.length() * size * 0.55f;
        }
    }

    // ============================================================
    //  几何
    // ============================================================

    public static final class Geometry {
        public final DynamicIslandState.Frame frame;
        public final IslandView view;
        public final float viewportWidth;

        Geometry(DynamicIslandState.Frame frame, IslandView view, float viewportWidth) {
            this.frame = frame;
            this.view = view;
            this.viewportWidth = viewportWidth;
        }

        public float left() { return (viewportWidth - view.width) / 2f; }
        public float top() { return frame.top(); }
    }

    // ============================================================
    //  NanoVG 绘制
    // ============================================================

    public void paint(DynamicIslandPainter.Surface surface, IslandView view,
                      DynamicIslandState.Frame frame, float viewportWidth) {
        final Geometry geo = new Geometry(frame, view, viewportWidth);
        surface.clip(geo.left(), geo.top(), view.width, view.height, () -> {
            float centerY = geo.top() + PAD_TOP + TITLE_SIZE / 2f;
            // Title 居中（按 § 码分段着色）
            if (!view.titleSegments.isEmpty()) {
                drawSegments(surface, view.titleSegments, geo.left() + view.width / 2f,
                        centerY, TITLE_SIZE, FONT_TITLE);
            }

            // Subtitle 居中，在 title 下方
            if (!view.subtitleSegments.isEmpty()) {
                float sy = geo.top() + PAD_TOP + TITLE_SIZE + TITLE_SUB_GAP + SUBTITLE_SIZE / 2f;
                drawSegments(surface, view.subtitleSegments, geo.left() + view.width / 2f,
                        sy, SUBTITLE_SIZE, FONT_SUB);
            }
        });
    }

    /** 按分段颜色居中绘制一行文本（x 逐段推进，总宽不含 § 码）。 */
    private static void drawSegments(DynamicIslandPainter.Surface surface, List<Segment> segs,
                                     float centerX, float y, float size, Font font) {
        float x = centerX - segmentsWidth(segs, size, font) / 2f;
        for (Segment s : segs) {
            surface.text(s.text, x, y, size, s.color, font);
            x += widthOf(s.text, size, font);
        }
    }

    // ============================================================
    //  清理
    // ============================================================

    public void clear() {
        title = "";
        subtitle = "";
        durationMs = 0L;
        activeView = null;
    }
}
