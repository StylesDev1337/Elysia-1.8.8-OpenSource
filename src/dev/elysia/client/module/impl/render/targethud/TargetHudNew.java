package dev.elysia.client.module.impl.render.targethud;

import dev.elysia.client.nvg.render.RenderUtil;

/**
 * Mode "New" —— 280x88 大卡 + 百分比 + 粗血条（Southside TargetHudLarge）。
 */
public final class TargetHudNew extends TargetHudStyle {

    private static final float W = 280f;
    private static final float H = 88f;

    @Override
    public void draw(float x, float y, boolean main) {
        float oy = offsetAnimation.get();
        if (oy <= -H) return;
        float cy = y + oy;

        RenderUtil.drawRoundedRect(x, cy, W, H, 16f, 0x33000000);
        RenderUtil.drawRoundedRect(x + 1f, cy + 1f, W - 2f, H - 2f, 15f, 0x2D08090E);
        updateHealth();
        int pct = Math.round(healthAnimation.get() * 100f);

        String name = player != null ? player.getName() : "";
        float size = 18f;
        float th = TargetHudUtil.textHeight(size, TargetHudUtil.SEMIBOLD);
        float midY = cy + 18f + th / 2f;
        TargetHudUtil.text(name, x + 18f, midY, -1, size, TargetHudUtil.SEMIBOLD);

        String pctText = pct + "%";
        float pctW = TargetHudUtil.textWidth(pctText, 15f, TargetHudUtil.MONO_BOLD);
        TargetHudUtil.text(pctText, x + W - 18f - pctW, midY, -1, 15f, TargetHudUtil.MONO_BOLD);

        float barX = x + 18f;
        float barY = cy + H - 18f - 8f;
        float barW = W - 36f;
        float barH = 8f;
        RenderUtil.drawRoundedRect(barX, barY, barW, barH, barH / 2f, 0xB412141C);
        RenderUtil.drawRoundedRect(barX, barY, barW, barH / 2f, barH / 2f, 0x19FFFFFF);
        float fill = barW * healthAnimation.get();
        if (fill > 0f) {
            RenderUtil.drawRoundedRect(barX, barY, fill, barH, barH / 2f, 0xFF7094FF);
        }
    }
}
