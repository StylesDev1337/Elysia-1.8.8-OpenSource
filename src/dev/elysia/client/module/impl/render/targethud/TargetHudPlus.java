package dev.elysia.client.module.impl.render.targethud;

import dev.elysia.client.nvg.render.RenderUtil;

import java.awt.Color;

/**
 * Mode "Plus" —— 头像 + 文字 + 文字宽度血条（Southside TargetHudCompact）。
 */
public final class TargetHudPlus extends TargetHudStyle {

    private static final float H = 40f;

    @Override
    public void draw(float x, float y, boolean main) {
        float oy = offsetAnimation.get();
        if (oy < -H) return;
        float cy = y + oy;

        String name = player != null ? player.getName() : "";
        double hp = player != null ? Math.round(player.getHealth() * 10d) / 10d : 0d;
        String text = name + " " + hp + " HP";

        float size = 20f;
        float pad = 6f;
        float tw = TargetHudUtil.textWidth(text, size, TargetHudUtil.SEMIBOLD);
        float th = TargetHudUtil.textHeight(size, TargetHudUtil.SEMIBOLD);
        float w = pad * 2f + tw + 40f;

        RenderUtil.drawRoundedRect(x, cy, w, H, 8f, new Color(0, 0, 0, 100).getRGB());
        TargetHudUtil.roundedRectVaried(x, cy, w, H, new Color(0, 0, 0, 80).getRGB(),
                10f, 10f, 0.01f, 0.01f);
        TargetHudUtil.drawFace(player, x + pad, cy + pad, 28f);

        TargetHudUtil.text(text, x + pad + 40f, cy + pad + th / 2f, TargetHudUtil.ACCENT, size, TargetHudUtil.SEMIBOLD);

        // 文字下方的血条（宽度 = 文字宽度）
        float barX = x + pad + 40f;
        float barY = cy + H - pad - 6f;
        float barH = 6f;
        RenderUtil.drawRoundedRect(barX, barY, tw, barH, 3f, new Color(0, 0, 0, 80).getRGB());
        updateHealth();
        float fill = tw * healthAnimation.get();
        if (fill > 0f) {
            RenderUtil.drawRoundedRect(barX, barY, fill, barH, 3f, TargetHudUtil.healthColor(healthPct()));
        }
    }
}
