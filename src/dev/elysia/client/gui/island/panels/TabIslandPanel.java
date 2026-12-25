package dev.elysia.client.gui.island.panels;

import com.google.common.collect.ComparisonChain;
import com.google.common.collect.Ordering;
import dev.elysia.client.gui.island.DynamicIslandPainter;
import dev.elysia.client.gui.island.DynamicIslandState;
import dev.elysia.client.nvg.NanoVGQueue;
import cc.polyfrost.oneconfig.renderer.font.Font;
import cc.polyfrost.oneconfig.renderer.font.Fonts;
import dev.elysia.client.nvg.render.RenderUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.world.WorldSettings;

import java.awt.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Tab 玩家列表的「灵动岛面板」——把原版按住 Tab 弹出的玩家列表接进灵动岛。
 *
 * <p>按住 Tab 时：拦截原版 {@code GuiPlayerTabOverlay} 的绘制，改为让灵动岛外壳
 * morph 成一块宽面板，在里面按列渲染在线玩家（头像 + 名字 + ping）。松开 Tab 后
 * 外壳自动收回胶囊。
 *
 * <p>分层（沿用 ChestIslandPanel 的约定）：
 * <ul>
 *   <li>NanoVG 帧内：外壳 / 行底色 / 名字 / ping 数值；</li>
 *   <li>{@link NanoVGQueue#glAfter(Runnable)}：真实玩家头像（GL 纹理，浮在外壳之上）。</li>
 * </ul>
 */
public final class TabIslandPanel {

    private static final Minecraft mc = Minecraft.getMinecraft();

    /** 是否启用「Tab 玩家列表接入灵动岛」（HUD 设置可调，持久化到 island.json）。 */
    public static boolean tabIslandEnabled = true;

    // ---- 布局常量（逻辑像素）----
    private static final float ROW_H = 20f;          // 每行高度
    private static final float NAME_SIZE = 9f;      // 玩家名字号
    private static final float PING_SIZE = 9f;      // ping 字号（与名字齐平，数字对齐更整齐）
    private static final float TITLE_SIZE = 10f;    // 标题字号
    private static final float PAD_X = 10f;         // 列内左右留白
    private static final float PAD_TOP = 8f;        // 顶部留白
    private static final float PAD_BOTTOM = 8f;     // 底部留白
    private static final float HEADER_GAP = 7f;     // 标题与首行间距（含 1px 分隔线）
    private static final float COL_GAP = 12f;       // 列间距
    private static final int MAX_PER_COL = 12;      // 每列最多行数
    private static final int MAX_COLS = 5;          // 最多列数
    private static final float MIN_COL_W = 130f;    // 列最小宽度
    private static final float NAME_PING_GAP = 8f;  // 名字与 ping 的间距

    // 等宽字体：名字/ping 用 Regular，标题/人数用 Bold。
    // 等宽保证每个数字/字母同宽，ping 列和名字截断不会随内容跳动。
    private static final Font FONT = Fonts.MONO;
    private static final Font FONT_TITLE = Fonts.SPACE_GROTESK_BOLD;

    /** ping 预留列宽（按 3 位数字算，固定不变 → 名字区宽度稳定、数字右对齐）。 */
    private static float pingColWidth() {
        return RenderUtil.getStringWidth("888", PING_SIZE, FONT) + 2f;
    }

    /** 本帧活跃视图，由 render() 内现场采样后直接使用，无跨事件桥接。 */
    private static volatile IslandView activeView;

    public static void setActiveView(IslandView view) { activeView = view; }
    public static IslandView activeView() { return activeView; }

    private TabIslandPanel() { }

    public static TabIslandPanel instance() {
        return Holder.INSTANCE;
    }

    private static final class Holder {
        private static final TabIslandPanel INSTANCE = new TabIslandPanel();
    }

    // ============================================================
    //  数据模型
    // ============================================================

    public static final class Entry {
        public final String plainName;
        public final String suffix;          // 新增：服务器后缀，如 "[MVP+]"，无则 ""
        public final int nameColor;
        public final int ping;
        public final boolean spectator;
        public final net.minecraft.util.ResourceLocation skin;
        public final boolean dev;
        public final boolean bestUser;
        public final boolean runawayDog;

        Entry(String plainName, String suffix, int nameColor, int ping, boolean spectator,
              net.minecraft.util.ResourceLocation skin,
              boolean dev, boolean bestUser, boolean runawayDog) {
            this.plainName = plainName;
            this.suffix = suffix == null ? "" : suffix;
            this.nameColor = nameColor;
            this.ping = ping;
            this.spectator = spectator;
            this.skin = skin;
            this.dev = dev;
            this.bestUser = bestUser;
            this.runawayDog = runawayDog;
        }
    }

    /** 一帧的玩家列表快照 + 计算好的布局。 */
    public static final class IslandView {
        public final List<Entry> entries;
        public final int cols;
        public final int rowsPerCol;
        public final float colWidth;
        public final float panelWidth;
        public final float panelHeight;

        IslandView(List<Entry> entries, int cols, int rowsPerCol,
                   float colWidth, float panelWidth, float panelHeight) {
            this.entries = entries;
            this.cols = cols;
            this.rowsPerCol = rowsPerCol;
            this.colWidth = colWidth;
            this.panelWidth = panelWidth;
            this.panelHeight = panelHeight;
        }

        public DynamicIslandState.Panel panel() {
            return new DynamicIslandState.Panel(panelWidth, panelHeight,
                    DynamicIslandState.IDLE_TOP, DynamicIslandState.RADIUS);
        }
    }

    /** 与原版 GuiPlayerTabOverlay.PlayerComparator 一致的排序。 */
    private static final Ordering<NetworkPlayerInfo> ORDER =
            Ordering.from(new Comparator<NetworkPlayerInfo>() {
                @Override
                public int compare(NetworkPlayerInfo a, NetworkPlayerInfo b) {
                    ScorePlayerTeam ta = a.getPlayerTeam();
                    ScorePlayerTeam tb = b.getPlayerTeam();
                    return ComparisonChain.start()
                            .compareTrueFirst(a.getGameType() != WorldSettings.GameType.SPECTATOR,
                                    b.getGameType() != WorldSettings.GameType.SPECTATOR)
                            .compare(ta != null ? ta.getRegisteredName() : "",
                                    tb != null ? tb.getRegisteredName() : "")
                            .compare(a.getGameProfile().getName(), b.getGameProfile().getName())
                            .result();
                }
            });

    // ============================================================
    //  采样
    // ============================================================

    /** 当前是否应展示 Tab 岛：模块开启、按住 Tab、有玩家、功能开启、单人 ≤1 人时让位原版。 */
    public static boolean shouldShow() {
        // 模块整个关掉时必须让位原版 Tab：否则 GuiIngame 会拦截原版玩家列表，
        // 而灵动岛本身又不画 → 按住 Tab 什么都不显示。
        if (!dev.elysia.client.module.impl.render.DynamicIsland.INSTANCE.isEnabled()) return false;
        if (!tabIslandEnabled) return false;
        if (mc.thePlayer == null || mc.theWorld == null) return false;
        if (!mc.gameSettings.keyBindPlayerList.isKeyDown()) return false;
        NetHandlerPlayClient nh = mc.thePlayer.sendQueue;
        if (nh == null) return false;
        int size = nh.getPlayerInfoMap().size();
        // 与原版一致：单人局域网且只有自己、又无记分项时不显示
        if (mc.isIntegratedServerRunning() && size <= 1) return false;
        return true;
    }

    /**
     * 现场采样玩家列表并按当前视口宽度排版。shouldShow() 为 false 时返回 null 并清空旧视图。
     */
    public IslandView sample(float viewportWidth) {
        if (!shouldShow()) {
            activeView = null;
            return null;
        }
        NetHandlerPlayClient nh = mc.thePlayer.sendQueue;
        List<NetworkPlayerInfo> list = ORDER.sortedCopy(nh.getPlayerInfoMap());
        if (list.size() > 80) list = list.subList(0, 80);
        if (list.isEmpty()) {
            activeView = null;
            return null;
        }

        List<Entry> entries = new ArrayList<Entry>(list.size());
        float maxNameW = 0f;
        for (NetworkPlayerInfo info : list) {
            String name = displayName(info);
            String plain = EnumChatFormatting.getTextWithoutFormattingCodes(name);
            String rawName = info.getGameProfile().getName();
            String suffix = extractSuffix(info);          // ★ 新增

            boolean dev        = "ImNotElysia_".equals(rawName);
            boolean bestUser   = "Rocket_l_1".equals(rawName);
            boolean runawayDog = "Lroz_".equals(rawName);

            entries.add(new Entry(plain, suffix, firstColor(name), info.getResponseTime(),
                    info.getGameType() == WorldSettings.GameType.SPECTATOR,
                    info.getLocationSkin(), dev, bestUser, runawayDog));

            // ★ 列宽要按「前缀/名字 + 后缀」整串算
            float rowW = RenderUtil.getStringWidth(plain, NAME_SIZE, FONT);
            if (!suffix.isEmpty()) {
                rowW += RenderUtil.getStringWidth(" " + suffix, NAME_SIZE, FONT);
            }
            maxNameW = Math.max(maxNameW, rowW);
        }

        // 理想列宽：头像 10 + 间距 + 名字 + 间距 + 固定 ping 列
        float idealColW = PAD_X * 2f + 10f + 4f + maxNameW + NAME_PING_GAP + pingColWidth();
        float available = Math.max(MIN_COL_W, viewportWidth - 16f);

        int count = entries.size();
        int cols = Math.max(1, Math.min(MAX_COLS, (count + MAX_PER_COL - 1) / MAX_PER_COL));
        // 窄视口放不下时先减列（至少 1 列），保证每列不小于 MIN_COL_W
        while (cols > 1 && cols * MIN_COL_W + (cols - 1) * COL_GAP > available) {
            cols--;
        }
        int rowsPerCol = (count + cols - 1) / cols;

        float colWidth = Math.max(MIN_COL_W, idealColW);
        float panelWidth = cols * colWidth + (cols - 1) * COL_GAP;
        if (panelWidth > available) {
            colWidth = Math.max(MIN_COL_W,
                    (available - (cols - 1) * COL_GAP) / cols);
            panelWidth = cols * colWidth + (cols - 1) * COL_GAP;
        }

        float panelHeight = PAD_TOP + TITLE_SIZE + HEADER_GAP
                + rowsPerCol * ROW_H + PAD_BOTTOM;

        IslandView view = new IslandView(Collections.unmodifiableList(entries),
                cols, rowsPerCol, colWidth, panelWidth, panelHeight);
        activeView = view;
        return view;
    }

    private static String displayName(NetworkPlayerInfo info) {
        String base;
        if (info.getDisplayName() != null) {
            base = info.getDisplayName().getFormattedText();
        } else {
            base = ScorePlayerTeam.formatPlayerName(info.getPlayerTeam(),
                    info.getGameProfile().getName());
        }
        return base;
    }

    /** 取"名字之外"的部分作为服务器后缀（去掉格式码）。 */
    private static String extractSuffix(NetworkPlayerInfo info) {
        String full = displayName(info);
        String plainFull = EnumChatFormatting.getTextWithoutFormattingCodes(full);
        String rawName = info.getGameProfile().getName();

        // 整串里去掉原始名字，剩下的就是前缀/后缀（常见如 "[MVP+] Player001" 或 "Player001 [MVP+]"）
        int idx = plainFull.indexOf(rawName);
        if (idx < 0) {
            // 名字被格式码拆开或改名了，退化为整串当后缀（去掉玩家名本身）
            return plainFull.equals(rawName) ? "" : plainFull;
        }
        String before = plainFull.substring(0, idx).trim();
        String after = plainFull.substring(idx + rawName.length()).trim();

        // 优先取"名字之后"的部分（即 suffix），没有就把前缀也拼上
        if (!after.isEmpty()) return before.isEmpty() ? after : before + " " + after;
        return before;
    }

    /** MC 16 色码（§0-§f）对应的 RGB，索引为 colorIndex。 */
    private static final int[] MC_COLORS = {
            0x000000, 0x0000AA, 0x00AA00, 0x00AAAA,
            0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
            0x555555, 0x5555FF, 0x55FF55, 0x55FFFF,
            0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF
    };

    /** 从 § 格式化名字里取第一个颜色码，映射成 NanoVG 用的 0xAARRGGBB；没有则返回 -1。 */
    private static int firstColor(String formatted) {
        if (formatted == null) return -1;
        for (int i = 0; i + 1 < formatted.length(); i++) {
            if (formatted.charAt(i) == '\u00a7') {
                EnumChatFormatting f = colorByCode(formatted.charAt(i + 1));
                if (f != null && f.isColor()) {
                    int idx = f.getColorIndex();
                    if (idx >= 0 && idx < MC_COLORS.length) {
                        return 0xFF000000 | MC_COLORS[idx];
                    }
                }
            }
        }
        return -1;
    }

    private static EnumChatFormatting colorByCode(char code) {
        for (EnumChatFormatting f : EnumChatFormatting.values()) {
            if (f.toString().length() == 2 && f.toString().charAt(1) == code) {
                return f;
            }
        }
        return null;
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

        /** 内容按最终面板宽度居中，morph 过程中不左右抖动（同 ChestIslandPanel）。 */
        public float left() { return (viewportWidth - view.panelWidth) / 2f; }
        public float top() { return frame.top(); }

        public float colX(int col) { return left() + col * (view.colWidth + COL_GAP); }
        public float rowY(int row) {
            return top() + PAD_TOP + TITLE_SIZE + HEADER_GAP + row * ROW_H;
        }
    }

    // ============================================================
    //  NanoVG 内容绘制（外壳之上、头像之下）
    // ============================================================

    /** 绘制标题、每行底色、名字与 ping。头像由 {@link #enqueueFaces} 在 GL 层补上。 */
    public void paint(DynamicIslandPainter.Surface surface, IslandView view,
                      DynamicIslandState.Frame frame, float viewportWidth) {
        final Geometry geo = new Geometry(frame, view, viewportWidth);
        surface.clip(geo.left(), geo.top(), view.panelWidth, view.panelHeight, new Runnable() {
            @Override
            public void run() {
                float titleY = geo.top() + PAD_TOP + TITLE_SIZE / 2f;

                // 标题 + 人数（等宽粗体）
                surface.text("ONLINE PLAYERS", geo.left() + PAD_X, titleY, TITLE_SIZE,
                        DynamicIslandPainter.accent(), FONT_TITLE);
                String count = "[" + view.entries.size() + "]";
                surface.text(count, geo.left() + view.panelWidth - PAD_X
                                - surface.measure(count, TITLE_SIZE, FONT_TITLE),
                        titleY, TITLE_SIZE, DynamicIslandPainter.DETAIL, FONT_TITLE);

                // 标题分隔线
                float sepY = geo.top() + PAD_TOP + TITLE_SIZE + 2f;
                surface.line(geo.left() + PAD_X, sepY,
                        geo.left() + view.panelWidth - PAD_X, sepY, 0.5f, 0x28FFFFFF);

                float pingW = pingColWidth();
                for (int i = 0; i < view.entries.size(); i++) {
                    int col = i / view.rowsPerCol;
                    int row = i % view.rowsPerCol;
                    float x = geo.colX(col);
                    float y = geo.rowY(row);
                    Entry entry = view.entries.get(i);

                    // 斑马纹行底色
                    if ((row & 1) == 0) {
                        surface.rounded(x + 1f, y, view.colWidth - 2f, ROW_H - 1f, 4f,
                                0x14FFFFFF);
                    }
                    // 头像占位暗底（真实头像在 GL 层覆盖）
                    surface.rounded(x + 3f, y + 3.5f, 10f, 10f, 3f, 0x30FFFFFF);

                    // ping 固定右对齐列：名字区宽度不随 ping 位数变化
                    float pingRight = x + view.colWidth - PAD_X;
                    float pingLeft = pingRight - pingW;

                    // 名字（等宽；spectators 用柔和灰，队伍色优先）
                    float nameX = x + PAD_X + 10f + 4f;
                    float nameW = Math.max(12f, pingLeft - NAME_PING_GAP - nameX);

                    String displayName;
                    int nameColor;
                    if (entry.dev) {
                        displayName = "[Dev] " + entry.plainName + suffixOf(entry);
                        nameColor = RenderUtil.rainbowSoft();
                    } else if (entry.bestUser) {
                        displayName = "[BestUser] " + entry.plainName + suffixOf(entry);
                        nameColor = 0xFFFFD54F;
                    } else if (entry.runawayDog) {
                        displayName = "[Runaway] " + entry.plainName + suffixOf(entry);
                        nameColor = 0xFF9AD0FF;
                    } else {
                        displayName = entry.plainName + suffixOf(entry);
                        nameColor = entry.nameColor >= 0 ? entry.nameColor
                                : entry.spectator ? 0xFF9AA3B2 : DynamicIslandPainter.TEXT;
                    }
                    String name = fitMono(displayName, NAME_SIZE, nameW, surface);
                    surface.text(name, nameX, y + ROW_H / 2f - 0.5f, NAME_SIZE, nameColor, FONT);
                }
            }
        });
    }

    private static String suffixOf(Entry e) {
        return e.suffix == null || e.suffix.isEmpty() ? "" : " " + e.suffix;
    }

    /** 用等宽字体测量并做省略号截断（共享的 fit 不带字体参数）。 */
    private static String fitMono(String text, float size, float width,
                                  DynamicIslandPainter.Surface surface) {
        if (text == null || text.isEmpty() || width <= 0f) return "";
        if (surface.measure(text, size, FONT) <= width + 0.01f) return text;
        if (surface.measure("...", size, FONT) > width) return "";
        int end = text.length();
        while (end > 0 && surface.measure(text.substring(0, end) + "...", size, FONT) > width) {
            end = text.offsetByCodePoints(end, -1);
        }
        return text.substring(0, end) + "...";
    }

    private static int pingColor(int ping) {
        if (ping < 0) return 0xFF808A99;
        if (ping < 80) return 0xFF55FF55;
        if (ping < 150) return 0xFFB0E057;
        if (ping < 300) return 0xFFFFD54F;
        if (ping < 600) return 0xFFFF9E3D;
        return 0xFFFF5555;
    }

    // ============================================================
    //  GL 头像绘制（nvg 帧之后，浮在外壳与名字之上）
    // ============================================================

    /** 把每个玩家的真实头像排进 glAfter 队列。必须每帧调用。 */
    public void enqueueFaces(final IslandView view, final DynamicIslandState.Frame frame,
                             final float viewportWidth) {
        NanoVGQueue.glAfter(new Runnable() {
            @Override
            public void run() {
                drawFaces(view, frame, viewportWidth);
            }
        });
    }

    private static void drawFaces(IslandView view, DynamicIslandState.Frame frame,
                                  float viewportWidth) {
        if (mc.getTextureManager() == null) return;
        Geometry geo = new Geometry(frame, view, viewportWidth);

        GlStateManager.color(1f, 1f, 1f, 1f);
        GlStateManager.enableTexture2D();
        GlStateManager.enableAlpha();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);

        for (int i = 0; i < view.entries.size(); i++) {
            Entry entry = view.entries.get(i);
            if (entry.skin == null) continue;
            int col = i / view.rowsPerCol;
            int row = i % view.rowsPerCol;
            int x = Math.round(geo.colX(col) + 3f);
            int y = Math.round(geo.rowY(row) + 3.5f);

            try {
                mc.getTextureManager().bindTexture(entry.skin);
                // 脸部：skin (8,8) 8x8，播放 10x10；帽子层 (40,8)
                Gui.drawScaledCustomSizeModalRect(x, y, 8f, 8f, 8, 8, 10, 10, 64f, 64f);
                Gui.drawScaledCustomSizeModalRect(x, y, 40f, 8f, 8, 8, 10, 10, 64f, 64f);
            } catch (Throwable ignored) {
                // 皮肤纹理尚未加载好：跳过本帧，下一帧重试
            }
        }

        GlStateManager.color(1f, 1f, 1f, 1f);
    }
}
