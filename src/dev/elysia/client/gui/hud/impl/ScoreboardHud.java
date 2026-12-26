package dev.elysia.client.gui.hud.impl;

import dev.elysia.client.gui.hud.Position;
import dev.elysia.client.util.client.Resolution;
import dev.elysia.client.gui.hud.ModuleHud;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.impl.render.HUD;
import dev.elysia.client.nvg.font.Fonts;
import dev.elysia.client.nvg.render.RenderUtil;
import net.minecraft.scoreboard.Score;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.Team;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Scoreboard HUD —— 把原版侧边栏计分板重绘成现代圆角卡片。
 *
 * <p>布局：
 * <ul>
 *   <li>整体大背景：圆角矩形 + 模糊 + 25% 黑；</li>
 *   <li>标题栏：贴顶通栏，上两角圆角、下两角直角，50% 黑；</li>
 *   <li>宽高自适应内容：宽度取标题与最宽行的最大值 + 左右 padding。</li>
 * </ul>
 */
public class ScoreboardHud extends ModuleHud {

    // 尺寸
    // 排版（Space Grotesk：行高 1.276em / 字面略大，标题 11.5 Bold，正文 9.5 Medium，行距 13）
    private static final float PAD_X = 9f;
    private static final float PAD_Y = 6f;
    private static final float TITLE_H = 19f;
    private static final float LINE_H = 13f;
    private static final float RADIUS = 4f;
    private static final float TITLE_FONT = 11.5f;
    private static final float LINE_FONT = 9.5f;

    // 颜色
    private static final int TEXT_COLOR = 0xFFFFFFFF;
    private static final int TITLE_TEXT = 0xFFFFFFFF;

    // 当前渲染数据
    private String title = "";
    private final List<String> lines = new ArrayList<>();

    public ScoreboardHud(Module owner) {
        super(owner, Position.AnchorPosition.BOTTOM_LEFT.ordinal());
    }

    // ============================================================
    //  数据采集
    // ============================================================

    @Override
    protected void update() {
        lines.clear();
        title = "";

        if (mc.theWorld == null || mc.thePlayer == null) return;
        Scoreboard sb = mc.theWorld.getScoreboard();
        if (sb == null) return;
        ScoreObjective obj = sb.getObjectiveInDisplaySlot(1);
        if (obj == null) return;

        title = obj.getDisplayName();

        List<Score> scores = new ArrayList<>(sb.getSortedScores(obj));
        Collections.reverse(scores); // 1.8.8 getSortedScores 是降序，翻转成从上到下

        for (Score score : scores) {
            String name = score.getPlayerName();
            if (name == null) continue;

            Team team = sb.getPlayersTeam(name);
            String line;
            if (team != null) {
                line = team.formatString(name);
            } else {
                line = name;
            }
            lines.add(line);
        }
        if (!lines.isEmpty()) {
            lines.set(lines.size() - 1, "elysia.dev");
        } else {
            lines.add("elysia.dev");
        }
    }

    // ============================================================
    //  尺寸测量
    // ============================================================

    @Override
    public void measure() {
        // 构造期（Hud.<init> 调 getWidth → measure）环境未就绪，先给个占位尺寸
        if (mc == null || mc.theWorld == null || mc.thePlayer == null) {
            width = 80f;
            height = TITLE_H + PAD_Y * 2f;
            return;
        }

        // 渲染上下文（NanoVG / 字体）可能还没初始化
        try {
            float maxW = RenderUtil.getStringWidth(title, TITLE_FONT, Fonts.SPACE_GROTESK_BOLD);
            float lineH = RenderUtil.getTextHeight(LINE_FONT, Fonts.SPACE_GROTESK_MEDIUM);
            for (String line : lines) {
                float w = RenderUtil.getStringWidth(line, LINE_FONT, Fonts.SPACE_GROTESK_MEDIUM);
                if (w > maxW) maxW = w;
            }
            width = Math.max(maxW + PAD_X * 2f, 80f);
            height = TITLE_H + lines.size() * LINE_H + PAD_Y * 2f;
        } catch (Throwable t) {
            // NanoVG 还没创建 / 字体没加载，先用估算尺寸
            float maxW = Math.max(title.length(), 10) * TITLE_FONT * 0.55f;
            for (String line : lines) {
                maxW = Math.max(maxW, line.length() * LINE_FONT * 0.55f);
            }
            width = Math.max(maxW + PAD_X * 2f, 80f);
            height = TITLE_H + lines.size() * LINE_H + PAD_Y * 2f;
        }
    }

    // ============================================================
    //  绘制
    // ============================================================

    @Override
    public void render(float x, float y) {
        if (title.isEmpty() && lines.isEmpty()) return;
//
//        // ★ blur 手动按 renderScale 换算到屏幕坐标
//        if (dev.elysia.client.nvg.render.BlurRenderer.isAvailable()) {
//            float s = renderScale;
//            final float bx = x * s;            // 或 originX + (x - originX) * s，看 ModuleHud 的缩放中心
//            final float by = y * s;
//            final float bw = width * s;
//            final float bh = height * s;
//            final float br = RADIUS * s;
//            dev.elysia.client.nvg.NanoVGQueue.gl(() ->
//                    dev.elysia.client.nvg.render.BlurRenderer.render(bx, by, bw, bh, br));
//        }

        // 大背景：圆角 + 主题底色（不再用 WithBlur，blur 单独画了）
        RenderUtil.drawRoundedRect(x, y, width, height, RADIUS, HUD.panelBg());

        // 标题栏：通栏，上两角圆角、下两角直角，次级底色
        RenderUtil.drawRoundedRectVaried(x, y, width, TITLE_H,
                HUD.panelHeaderBg(), RADIUS, RADIUS, 0f, 0f);

        // 标题文字居中
        float titleTextW = RenderUtil.getStringWidth(title, TITLE_FONT, Fonts.SPACE_GROTESK_BOLD);
        float titleTextX = x + (width - titleTextW) / 2f;
        float titleTextY = y + (TITLE_H - RenderUtil.getTextHeight(TITLE_FONT, Fonts.SPACE_GROTESK_BOLD)) / 2f;
        RenderUtil.drawStringFormatted(title, titleTextX, titleTextY, TITLE_TEXT, TITLE_FONT, false, Fonts.SPACE_GROTESK_BOLD);

        // 内容行
        float cursorY = y + TITLE_H + PAD_Y;
        for (String line : lines) {
            RenderUtil.drawStringFormatted(line, x + PAD_X, cursorY, TEXT_COLOR, LINE_FONT, false, Fonts.SPACE_GROTESK_MEDIUM);
            cursorY += LINE_H;
        }
    }

    // ============================================================
    //  默认位置
    // ============================================================

    @Override
    protected float getDefaultX() {
        // 贴右边缘，留 6px 边距
        return Resolution.getScaledWidth() - width * getScale() - 6f;
    }

    @Override
    protected float getDefaultY() {
        // 垂直居中
        return Resolution.getScaledHeight() / 2f - height * getScale() / 2f;
    }

    public static boolean shouldHideVanilla() {
        return dev.elysia.client.module.impl.render.Scoreboard.INSTANCE.isEnabled();
    }
}