package cc.polyfrost.oneconfig.gui.pages;

import cc.polyfrost.oneconfig.internal.assets.SVGs;
import cc.polyfrost.oneconfig.renderer.NanoVGHelper;
import cc.polyfrost.oneconfig.renderer.font.Fonts;
import cc.polyfrost.oneconfig.utils.InputHandler;
import cc.polyfrost.oneconfig.internal.assets.Colors;

public class CreditsPage extends Page {

    public CreditsPage() {
        super("Introduction");
    }

    @Override
    public void draw(long vg, int x, int y, InputHandler inputHandler) {
        final NanoVGHelper nvg = NanoVGHelper.INSTANCE;

        // 内容区宽度 1056。两列各占一半，中心分别在中点。
        final float contentWidth = 1056f;
        final float centerX = x + contentWidth / 2f;
        final float leftColumnX = x + contentWidth * 0.25f;   // 左列中心
        final float rightColumnX = x + contentWidth * 0.75f;  // 右列中心

        // ---- 1. Logo（居中） ----
        float logoSize = 100f;
        nvg.drawSvg(vg, SVGs.LOGO,
                centerX - logoSize / 2f, y + 20f,
                logoSize, logoSize);

        // ---- 2. 标题（居中） ----
        String title = "Elysia Client";
        float titleSize = 40f;
        float titleW = nvg.getTextWidth(vg, title, titleSize, Fonts.SEMIBOLD);
        nvg.drawText(vg, title,
                centerX - titleW / 2f, y + 150f,
                Colors.WHITE, titleSize, Fonts.SEMIBOLD);

        // ---- 3. 副标题（居中） ----
        String subtitle = "A modern Minecraft client for 1.8.8";
        float subtitleSize = 13f;
        float subtitleW = nvg.getTextWidth(vg, subtitle, subtitleSize, Fonts.REGULAR);
        nvg.drawText(vg, subtitle,
                centerX - subtitleW / 2f, y + 175f,
                Colors.WHITE_60, subtitleSize, Fonts.REGULAR);

        // ---- 4. 分隔线（居中） ----
        nvg.drawLine(vg, centerX - 300f, y + 200f,
                centerX + 300f, y + 200f,
                1f, Colors.WHITE_20);

        // ============================================================
        //  左列
        // ============================================================
        float leftY = y + 230f;

        leftY = drawCenteredSection(nvg, vg, leftColumnX, leftY,
                "Introduction",
                new String[]{
                        "Nature is a lightweight, modern utility",
                        "client built for Minecraft 1.8.8.",
                        "It focuses on performance, clean visuals,",
                        "and a smooth user experience —",
                        "everything you need, nothing you don't."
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
        float rightY = y + 230f;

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
                        "Nature is closed-source software.",
                        "",
                        "This project uses OneConfig, licensed under",
                        "the GNU Lesser General Public License v3.0",
                        "(LGPL-3.0), as an unmodified library through",
                        "its public API.",
                        "",
                        "OneConfig source:",
                        "github.com/Polyfrost/OneConfig",
                        "",
                        "LGPL-3.0 permits closed-source linking, as",
                        "long as the library itself remains open and",
                        "its source is made available."
                });

        // ---- 5. Footer（居中） ----
        String footer = "Made with love by the Elysia Team.";
        float footerSize = 11f;
        float footerW = nvg.getTextWidth(vg, footer, footerSize, Fonts.REGULAR);
        nvg.drawText(vg, footer,
                centerX - footerW / 2f, y + 700f,
                Colors.WHITE_40, footerSize, Fonts.REGULAR);
    }

    /**
     * 画一个居中的小节：标题 + 多行正文。
     *
     * @return 下一节的起始 y（已经加上合适的间距）
     */
    private float drawCenteredSection(NanoVGHelper nvg, long vg,
                                      float centerX, float y,
                                      String title, String[] lines) {
        // 标题
        float titleSize = 18f;
        float titleW = nvg.getTextWidth(vg, title, titleSize, Fonts.SEMIBOLD);
        nvg.drawText(vg, title,
                centerX - titleW / 2f, y,
                Colors.WHITE, titleSize, Fonts.SEMIBOLD);

        // 正文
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

    @Override
    public boolean isBase() {
        return true;
    }
}