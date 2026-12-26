package dev.elysia.client.gui.hud.impl;

import dev.elysia.client.nvg.font.Font;
import dev.elysia.client.nvg.font.Fonts;
import dev.elysia.client.ElysiaClient;
import dev.elysia.client.gui.hud.ModuleHud;
import dev.elysia.client.module.impl.render.HUD;
import dev.elysia.client.module.impl.render.Watermark;
import dev.elysia.client.nvg.NanoVGQueue;
import dev.elysia.client.nvg.render.BlurRenderer;
import dev.elysia.client.nvg.render.RenderUtil;

/**
 * 水印 HUD —— 10% 黑 + blur + drop shadow 胶囊，左侧主题色竖条，
 * 客户端名随 HUD 主题色（Static / Double / Rainbow）动态变化，版本弱化显示。
 */
public class WatermarkHud extends ModuleHud {

    private static final String CLIENT_NAME = "Elysia";
    private static final String CLIENT_VERSION = ElysiaClient.VERSION;
    private static final float NAME_SIZE = 10.5f;
    private static final float VER_SIZE = 8.5f;
    private static final Font NAME_FONT = Fonts.SPACE_GROTESK_BOLD;
    private static final Font VER_FONT = Fonts.SPACE_GROTESK_MEDIUM;

    // ---- 布局 ----
    private static final float RADIUS = 6f;
    private static final float BAR_X = 5f;
    private static final float BAR_W = 2f;
    private static final float TEXT_LEFT = 12f;
    private static final float TEXT_RIGHT = 10f;
    private static final float VER_GAP = 5f;
    private static final float PAD_Y = 4f;

    private final Watermark module;

    private float nameHeight = 0f;
    private float verHeight = 0f;
    private float nameWidth = 0f;
    private float verWidth = 0f;
    private float textHeight = 0f;

    public WatermarkHud(Watermark module) {
        super(module, 0); // TOP_LEFT
        this.module = module;
    }

    @Override
    public void measure() {
        if (mc == null || NanoVGQueue.vg() == 0L) {
            this.width = 72f;
            this.height = 20f;
            return;
        }
        try {
            nameHeight = RenderUtil.getTextHeight(NAME_SIZE, NAME_FONT);
            verHeight = RenderUtil.getTextHeight(VER_SIZE, VER_FONT);
            nameWidth = RenderUtil.getStringWidth(CLIENT_NAME, NAME_SIZE, NAME_FONT);
            verWidth = RenderUtil.getStringWidth(CLIENT_VERSION, VER_SIZE, VER_FONT);
            if (nameHeight <= 0f) nameHeight = NAME_SIZE;
            if (verHeight <= 0f) verHeight = VER_SIZE;

            textHeight = Math.max(nameHeight, verHeight);
            this.width = TEXT_LEFT + nameWidth + VER_GAP + verWidth + TEXT_RIGHT;
            this.height = textHeight + PAD_Y * 2f;
        } catch (Throwable t) {
            this.width = 72f;
            this.height = 20f;
        }
    }

    @Override
    protected float getDefaultX() {
        return 4f;
    }

    @Override
    protected float getDefaultY() {
        return 4f;
    }

    @Override
    public void render(float x, float y) {
        if (mc == null || NanoVGQueue.vg() == 0L) return;

        float w = width;
        float h = height;
        int accent = HUD.accentColor();

        // 1) drop shadow（GL 队列的 blur 先于 NVG 帧执行，阴影不会盖住模糊底）
        RenderUtil.drawDropShadow(x, y, w, h, 2f, 1.5f, RADIUS, 0x40000000);

        // 2) 主题底色（Dark 10% 黑 / Light 10% 白）+ blur 胶囊底
        if (BlurRenderer.isAvailable()) {
            NanoVGQueue.gl(() -> BlurRenderer.render(x, y, w, h, RADIUS));
        }
        RenderUtil.drawRoundedRect(x, y, w, h, RADIUS, HUD.panelBg());

        // 3) 左侧主题色竖条 + 同色柔光
        float barY = y + PAD_Y;
        float barH = h - PAD_Y * 2f;
        RenderUtil.drawDropShadow(x + BAR_X, barY, BAR_W, barH, 3f, 0.01f, 1f,
                RenderUtil.withAlpha(accent, 0.45f));
        RenderUtil.drawRoundedRect(x + BAR_X, barY, BAR_W, barH, BAR_W / 2f, accent);

        // 4) 客户端名：逐字符取 HUD 主题色（Static / Double / Rainbow 全动态）
        float textX = x + TEXT_LEFT;
        float nameY = y + (h - nameHeight) / 2f;
        drawThemedText(CLIENT_NAME, textX, nameY, NAME_SIZE, NAME_FONT);

        // 5) 版本号：主题色弱化，跟随动画
        float verX = textX + nameWidth + VER_GAP;
        float verY = y + (h - verHeight) / 2f;
        RenderUtil.drawString(CLIENT_VERSION, verX, verY,
                RenderUtil.withAlpha(accent, 0.6f), VER_SIZE, VER_FONT, false);
    }

    private static void drawThemedText(String text, float x, float y,
                                       float size, Font font) {
        if (text == null || text.isEmpty()) return;
        int last = Math.max(1, text.length() - 1);
        float cursor = x;
        for (int i = 0; i < text.length(); i++) {
            String ch = String.valueOf(text.charAt(i));
            int color = HUD.accentColorAt(i / (float) last);
            RenderUtil.drawString(ch, cursor, y, color, size, font, false);
            cursor += RenderUtil.getStringWidth(ch, size, font);
        }
    }
}
