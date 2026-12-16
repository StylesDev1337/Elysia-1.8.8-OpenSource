package dev.elysia.client.module.impl.render.targethud;

import dev.elysia.client.nvg.render.RenderUtil;

/**
 * Mode "ModernVanilla" —— 160x40 内嵌深色圆角卡 + 血条（Southside TargetHudRounded）。
 */
public final class TargetHudModernVanilla extends TargetHudStyle {

    private static final float W = 160f;
    private static final float H = 40f;

    @Override
    public void draw(float x, float y, boolean main) {
        float oy = offsetAnimation.get();
        if (oy <= -H) return;
        float cy = y + oy;

        RenderUtil.drawRoundedRect(x, cy, W, H, 8f, 0x32FFFFFF);
        RenderUtil.drawRoundedRect(x + 1f, cy + 1f, W - 2f, H - 2f, 7f, 0x64141414);
        TargetHudUtil.drawFace(player, x + 8f, cy + 6f, 28f);

        String name = player != null ? player.getName() : "";
        float nameMax = W - 54f - 10f;
        TargetHudUtil.text(TargetHudUtil.truncate(name, 10f, TargetHudUtil.REGULAR, nameMax),
                x + 44f, cy + 13.5f, -1, 10f, TargetHudUtil.REGULAR);

        float barX = x + 44f;
        float barY = cy + 25f;
        float barW = W - 54f;
        float barH = 6f;
        updateHealth();
        RenderUtil.drawRoundedRect(barX, barY, barW, barH, 3f, 0x50000000);
        float fill = barW * healthAnimation.get();
        if (fill > 0f) {
            RenderUtil.drawRoundedRect(barX, barY, fill, barH, 3f, TargetHudUtil.healthColor(healthPct()));
        }
    }
}
