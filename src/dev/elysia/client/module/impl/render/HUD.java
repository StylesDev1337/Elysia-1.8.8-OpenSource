package dev.elysia.client.module.impl.render;

import dev.elysia.client.config.OneColor;
import dev.elysia.client.config.option.ColorOption;

import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.nvg.font.Font;
import dev.elysia.client.nvg.font.Fonts;
import dev.elysia.client.ElysiaClient;
import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.Render2DEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.DefaultOpen;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.setting.Dropdown;
import dev.elysia.client.nvg.render.RenderUtil;

/**
 * HUD：右下角只绘制 Build 信息与玩家名字。
 * 药水效果已拆分为独立 {@link PotionEffect} 模块。
 */
@DefaultOpen
public class HUD extends Module {
    public static final HUD INSTANCE = new HUD();

    // 保留默认色常量，供 WatermarkHud 等共用
    public static final int COLOR_4_START = 0xFF80ABFF;
    public static final int COLOR_4_END   = 0xFFA048FF;

    /** 主题色模式：Static 单色 / Double 双色渐变循环 / Rainbow 柔和彩虹。 */
    public final Dropdown colorMode = new Dropdown("Color Mode", "Static", "Static", "Double", "Rainbow");
    /** Static 主题色，同时是 Double 渐变的起始色。 */
    public final ColorOption themeColor = new ColorOption("Theme Color", false, new OneColor(COLOR_4_START));
    /** Double 渐变的第二个颜色。 */
    public final ColorOption secondColor = new ColorOption("Second Color", false, new OneColor(COLOR_4_END));

    /** 面板底色透明度（10% → 100%，默认 10% 对应原 0x1A）。 */
    public final Slider panelBgAlpha = new Slider("Panel BG Alpha", 10f, 0f, 100f, 1f);

    // ============================================================
    //  界面主题（Dark / Light）：所有 HUD + ClickGui 共用，运行时可切换
    // ============================================================

    /** 主题模式：Dark = 10% 黑底，Light = 10% 白底（两者都会 blur）。 */
    public final Dropdown themeMode = new Dropdown("Theme Mode", "Dark", "Dark", "Light");

    /** Dark 面板底：10% 黑。 */
    private static final int PANEL_BG_DARK = 0x1A000000;
    /** Light 面板底：10% 白。 */
    private static final int PANEL_BG_LIGHT = 0x1AFFFFFF;
    /** Dark 标题栏：18% 黑（比底色略重）。 */
    private static final int HEADER_BG_DARK = 0x2E000000;
    /** Light 标题栏：18% 白（比底色略亮）。 */
    private static final int HEADER_BG_LIGHT = 0x2EFFFFFF;

    /** 当前是否 Light 主题（未初始化 / 读配置失败时按 Dark）。每帧实时读取，改设置立即生效。 */
    public static boolean isLightTheme() {
        HUD hud = INSTANCE;
        if (hud == null || hud.themeMode == null) return false;
        try {
            return "Light".equalsIgnoreCase(hud.themeMode.getMode());
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 面板统一底色：Dark → 黑；Light → 白。透明度由 panelBgAlpha 百分比控制（默认 10%）。 */
    public static int panelBg() {
        int base = isLightTheme() ? PANEL_BG_LIGHT : PANEL_BG_DARK;
        // 原值 alpha 是 0x1A（约 10%）
        int baseAlpha = (base >>> 24) & 0xFF;
        float pct = 0.1f;
        try {
            HUD hud = INSTANCE;
            if (hud != null && hud.panelBgAlpha != null) {
                pct = hud.panelBgAlpha.getValue().floatValue() / 100f;
            }
        } catch (Throwable ignored) {}
        pct = Math.max(0f, Math.min(1f, pct));
        // 以原 10% 为基准缩放：用户调 10 → 保持 0x1A；调 100 → 不透明
        int alpha = (int) (baseAlpha * (pct / 0.1f));
        alpha = Math.max(0, Math.min(255, alpha));
        return (alpha << 24) | (base & 0xFFFFFF);
    }

    /** 按 alpha 缩放面板底色（淡入动画 / 高亮插值用），alpha 0~1。 */
    public static int panelBg(float alphaMul) {
        int c = panelBg();
        int a = (int) (((c >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, alphaMul)));
        return (a << 24) | (c & 0xFFFFFF);
    }

    /** 标题栏 / 次级层底色：Dark → 18% 黑；Light → 18% 白。 */
    public static int panelHeaderBg() {
        return isLightTheme() ? HEADER_BG_LIGHT : HEADER_BG_DARK;
    }

    /**
     * 控件 / 悬停行用的淡色叠加（给 alpha 0x00~0xFF）：
     * Dark 主题底色是白字白叠层（white, alpha）；Light 主题换成黑叠层（black, alpha），
     * 否则白底叠白什么都看不见。
     */
    public static int tint(int alpha) {
        int a = alpha & 0xFF;
        return (a << 24) | (isLightTheme() ? 0x000000 : 0xFFFFFF);
    }

    private static final float P_SIZE = 9.5f;
    private static final float P_LINE_HEIGHT = 12f;
    private static final float P_MARGIN_RIGHT = 0f;
    private static final float P_MARGIN_BOTTOM = 0f;

    protected HUD() {
        super("HUD", Category.RENDER);
        initialize();
    }

    /** 当前主题色：Static 单色 / Double 双色渐变循环 / Rainbow（RenderUtil.softRainbow）。 */
    public static int accentColor() {
        HUD hud = INSTANCE;
        if (hud == null) return COLOR_4_START;
        OneColor first = hud.themeColor.getValue();
        int c1 = first == null ? COLOR_4_START : first.getRGB();
        try {
            String mode = hud.colorMode.getMode();
            if ("Double".equalsIgnoreCase(mode)) {
                OneColor second = hud.secondColor.getValue();
                int c2 = second == null ? COLOR_4_END : second.getRGB();
                float t = (float) (0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 500.0));
                return RenderUtil.interpolateColor(c1, c2, t);
            }
            if ("Rainbow".equalsIgnoreCase(mode)) {
                return RenderUtil.softRainbow();
            }
        } catch (Throwable ignored) {
            // 配置未就绪时退回 Static 主题色
        }
        return c1;
    }

    /**
     * 按位置比例 t(0~1) 取主题色，供逐字符渐变文字使用：
     * Static 同色 / Double 双色随时间与位置循环渐变 / Rainbow 柔和彩虹偏移。
     */
    public static int accentColorAt(float t) {
        HUD hud = INSTANCE;
        if (hud == null) return COLOR_4_START;
        OneColor first = hud.themeColor.getValue();
        int c1 = first == null ? COLOR_4_START : first.getRGB();
        try {
            String mode = hud.colorMode.getMode();
            if ("Double".equalsIgnoreCase(mode)) {
                OneColor second = hud.secondColor.getValue();
                int c2 = second == null ? COLOR_4_END : second.getRGB();
                double wave = 0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 500.0 + t * Math.PI * 1.2);
                return RenderUtil.interpolateColor(c1, c2, (float) wave);
            }
            if ("Rainbow".equalsIgnoreCase(mode)) {
                return RenderUtil.rainbow((int) (t * 1400L), 0.35f, 0.85f);
            }
        } catch (Throwable ignored) {
            // 配置未就绪时退回 Static 主题色
        }
        return c1;
    }

    @Event
    public void onRender(Render2DEvent e) {
        if (mc.thePlayer == null) return;
        if (!isEnabled()) return;
        drawBuildInfo(e);
    }

    /** 右下角最底一行：Build 信息（主题色）+ 玩家名字（白色）。 */
    private void drawBuildInfo(Render2DEvent e) {
        float right = e.getSr().getScaledWidth() - P_MARGIN_RIGHT;
        float bottom = e.getSr().getScaledHeight() - P_MARGIN_BOTTOM;
        Font font = Fonts.SPACE_GROTESK_MEDIUM;

        String build = ElysiaClient.BUILD_VERSION + " - " + ElysiaClient.VERSION;
        String player = " - " + mc.thePlayer.getName();
        float buildW = RenderUtil.getStringWidth(build, P_SIZE, font);
        float playerW = RenderUtil.getStringWidth(player, P_SIZE, font);
        float y = bottom - P_LINE_HEIGHT;

        RenderUtil.drawString(build, right - buildW - playerW, y, accentColor(), P_SIZE, font, false);
        RenderUtil.drawString(player, right - playerW, y, 0xFFFFFFFF, P_SIZE, font, false);
    }
}
