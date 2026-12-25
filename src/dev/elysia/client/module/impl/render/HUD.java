package dev.elysia.client.module.impl.render;

import cc.polyfrost.oneconfig.config.core.OneColor;
import cc.polyfrost.oneconfig.config.options.impl.Color;
import cc.polyfrost.oneconfig.renderer.font.Font;
import cc.polyfrost.oneconfig.renderer.font.Fonts;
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
    public final Color themeColor = new Color("Theme Color", false, new OneColor(COLOR_4_START));
    /** Double 渐变的第二个颜色。 */
    public final Color secondColor = new Color("Second Color", false, new OneColor(COLOR_4_END));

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
