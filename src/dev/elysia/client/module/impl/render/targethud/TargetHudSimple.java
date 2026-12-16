package dev.elysia.client.module.impl.render.targethud;

import dev.elysia.client.nvg.render.RenderUtil;

/**
 * Mode "Simple" —— 扁平小卡 + 底部细血条（Southside TargetHudSimple）。
 */
public final class TargetHudSimple extends TargetHudStyle {

    private static final float W = 170f;
    private static final float H = 44f;

    @Override
    public void draw(float x, float y, boolean main) {
        float oy = offsetAnimation.get();
        if (oy < -H) return;
        float cy = y + oy;

        RenderUtil.drawRect(x, cy, W, H, 0xB4000000);
        TargetHudUtil.drawFace(player, x + 6f, cy + (H - 32f) / 2f, 32f);

        float tx = x + 44f;
        float faceY = cy + (H - 32f) / 2f;
        float faceCenterY = faceY + 16f;
        float nameY = faceCenterY - 4f;

        String name = player != null ? player.getName() : "";
        float nameMax = W - 6f - 44f - 10f;
        TargetHudUtil.text(TargetHudUtil.truncate(name, 10f, TargetHudUtil.SEMIBOLD, nameMax),
                tx, nameY, -1, 10f, TargetHudUtil.SEMIBOLD);

        updateHealth();
        String hp = String.format("%.1f HP", player != null ? player.getHealth() : 0f);
        TargetHudUtil.text(hp, tx, faceCenterY + 4f, 0xFFB4B4B4, 8f, TargetHudUtil.MONO);

        float barX = tx;
        float barY = faceY + 32f - 3f - 1f;
        float barW = W - 6f - 44f - 10f;
        float barH = 3f;
        RenderUtil.drawRect(barX, barY, barW, barH, 0x1EFFFFFF);
        float fill = barW * healthAnimation.get();
        if (fill > 0.5f) {
            RenderUtil.drawRect(barX, barY, fill, barH, 0xDCFFFFFF);
        }
    }
}
