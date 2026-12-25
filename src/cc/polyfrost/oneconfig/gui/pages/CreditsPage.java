package cc.polyfrost.oneconfig.gui.pages;

import cc.polyfrost.oneconfig.internal.assets.SVGs;
import cc.polyfrost.oneconfig.internal.assets.Colors;
import cc.polyfrost.oneconfig.renderer.NanoVGHelper;
import cc.polyfrost.oneconfig.renderer.font.Fonts;
import cc.polyfrost.oneconfig.utils.InputHandler;

public class CreditsPage extends Page {

    /** 内容总高度（用于滚动上限）。 */
    private static final float CONTENT_HEIGHT = 900f;
    /** 可视区高度（OneConfig 页面内容区，按你窗口实际高度调）。 */
    private static final float VIEW_HEIGHT = 620f;

    /** 当前滚动偏移（像素）。 */
    private float scrollY = 0f;
    /** 平滑滚动目标。 */
    private float scrollTarget = 0f;

    public CreditsPage() {
        super("Credits");
    }

    @Override
    public void draw(long vg, int x, int y, InputHandler inputHandler) {
        final NanoVGHelper nvg = NanoVGHelper.INSTANCE;

        // ---- 滚动处理：滚轮 + 平滑 ----
        double wheel = inputHandler.getDWheel();
        if (wheel != 0f) {
            scrollTarget -= wheel * 40f;
            scrollTarget = clamp(scrollTarget, 0f, Math.max(0f, CONTENT_HEIGHT - VIEW_HEIGHT));
        }
        scrollY += (scrollTarget - scrollY) * 0.25f;

        // 内容起点 y（加滚动偏移）
        final float contentY = y - scrollY;

        final float contentWidth = 1056f;
        final float centerX = x + contentWidth / 2f;
        final float leftColumnX = x + contentWidth * 0.25f;
        final float rightColumnX = x + contentWidth * 0.75f;

        // ---- 1. Logo ----
        float logoSize = 100f;
        nvg.drawSvg(vg, SVGs.LOGO,
                centerX - logoSize / 2f, contentY + 20f,
                logoSize, logoSize);

        // ---- 2. 标题 ----
        String title = "Elysia Client";
        float titleSize = 40f;
        float titleW = nvg.getTextWidth(vg, title, titleSize, Fonts.SEMIBOLD);
        nvg.drawText(vg, title,
                centerX - titleW / 2f, contentY + 150f,
                Colors.WHITE, titleSize, Fonts.SEMIBOLD);

        // ---- 3. 副标题 ----
        String subtitle = "An open-source Minecraft client for 1.8.8";
        float subtitleSize = 13f;
        float subtitleW = nvg.getTextWidth(vg, subtitle, subtitleSize, Fonts.REGULAR);
        nvg.drawText(vg, subtitle,
                centerX - subtitleW / 2f, contentY + 175f,
                Colors.WHITE_60, subtitleSize, Fonts.REGULAR);

        // ---- 4. 分隔线 ----
        nvg.drawLine(vg, centerX - 300f, contentY + 200f,
                centerX + 300f, contentY + 200f,
                1f, Colors.WHITE_20);

        // ============================================================
        //  左列
        // ============================================================
        float leftY = contentY + 230f;

        leftY = drawCenteredSection(nvg, vg, leftColumnX, leftY,
                "Introduction",
                new String[]{
                        "Elysia is a lightweight, modern utility",
                        "client built for Minecraft 1.8.8.",
                        "It is open source — anyone can read,",
                        "fork, and contribute to the code.",
                        "Everything you need, nothing you don't."
                });

        leftY += 40f;

        leftY = drawCenteredSection(nvg, vg, leftColumnX, leftY,
                "Features",
                new String[]{
                        "Custom ClickGui with drag-and-drop panels",
                        "Modern HUD system with per-component config",
                        "Microsoft account login (device code flow)",
                        "Smooth rotation framework and combat modules",
                        "Notification system with multiple styles"
                });

        // ============================================================
        //  右列
        // ============================================================
        float rightY = contentY + 230f;

        rightY = drawCenteredSection(nvg, vg, rightColumnX, rightY,
                "Credits",
                new String[]{
                        "OneConfig — Configuration framework",
                        "NanoVG — Vector graphics rendering",
                        "LWJGL — Java bindings for OpenGL",
                        "MinecraftAuth — Microsoft authentication"
                });

        rightY += 40f;

        rightY = drawCenteredSection(nvg, vg, rightColumnX, rightY,
                "License",
                new String[]{
                        "Elysia is open-source software,",
                        "licensed under the GNU General Public",
                        "License v3.0 (AGPL-3.0).",
                        "",
                        "You are free to use, study, share and",
                        "modify the source code, provided that",
                        "derivative works remain under the same",
                        "license and the original author is credited.",
                        "",
                        "Source code:",
                        "github.com/ImNotElysia/Elysia"
                });

        // ============================================================
        //  Special Thanks（居中，全宽一行）
        // ============================================================
        float thanksY = Math.max(leftY, rightY) + 50f;

        float thanksTitleW = nvg.getTextWidth(vg, "Special Thanks", 20f, Fonts.SEMIBOLD);
        nvg.drawText(vg, "Special Thanks",
                centerX - thanksTitleW / 2f, thanksY,
                Colors.WHITE, 20f, Fonts.SEMIBOLD);

        float thanksLineY = thanksY + 30f;
        String[] thanksLines = {
                "Developer: ImNotElysia_",
                "Best User: Alice (Rocket_l_1)"
        };
        for (String line : thanksLines) {
            float lw = nvg.getTextWidth(vg, line, 12f, Fonts.REGULAR);
            nvg.drawText(vg, line,
                    centerX - lw / 2f, thanksLineY,
                    Colors.WHITE_70, 12f, Fonts.REGULAR);
            thanksLineY += 18f;
        }

        // ---- Footer ----
        String footer = "Made with love by ImNotElysia.";
        float footerSize = 11f;
        float footerW = nvg.getTextWidth(vg, footer, footerSize, Fonts.REGULAR);
        nvg.drawText(vg, footer,
                centerX - footerW / 2f, thanksLineY + 30f,
                Colors.WHITE_40, footerSize, Fonts.REGULAR);
    }

    /**
     * 画一个居中的小节：标题 + 多行正文。
     *
     * @return 下一节的起始 y
     */
    private float drawCenteredSection(NanoVGHelper nvg, long vg,
                                      float centerX, float y,
                                      String title, String[] lines) {
        float titleSize = 18f;
        float titleW = nvg.getTextWidth(vg, title, titleSize, Fonts.SEMIBOLD);
        nvg.drawText(vg, title,
                centerX - titleW / 2f, y,
                Colors.WHITE, titleSize, Fonts.SEMIBOLD);

        float lineSize = 11f;
        float lineGap = 16f;
        float lineY = y + 26f;
        for (String line : lines) {
            if (!line.isEmpty()) {
                float lineW = nvg.getTextWidth(vg, line, lineSize, Fonts.REGULAR);
                nvg.drawText(vg, line,
                        centerX - lineW / 2f, lineY,
                        Colors.WHITE_70, lineSize, Fonts.REGULAR);
            }
            lineY += lineGap;
        }
        return lineY;
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    @Override
    public boolean isBase() {
        return true;
    }
}