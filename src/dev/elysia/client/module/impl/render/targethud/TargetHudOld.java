package dev.elysia.client.module.impl.render.targethud;

import dev.elysia.client.nvg.render.RenderUtil;

import java.awt.Color;

/**
 * Mode "Old" —— 纯文字胶囊（Southside TargetHudPill）。
 */
public final class TargetHudOld extends TargetHudStyle {

    @Override
    public void draw(float x, float y, boolean main) {
        String name = player != null ? player.getName() : "";
        double hp = player != null ? Math.round(player.getHealth() * 10d) / 10d : 0d;
        String text = name + " " + hp + " HP";

        float size = 28f;
        float pad = 8f;
        float tw = TargetHudUtil.textWidth(text, size, TargetHudUtil.SEMIBOLD);
        float th = TargetHudUtil.textHeight(size, TargetHudUtil.SEMIBOLD);
        float w = pad * 2f + tw;
        float h = th + pad * 2f;

        float oy = offsetAnimation.get();
        if (oy < -h) return;
        float cy = y + oy;

        RenderUtil.drawRoundedRect(x, cy, w, h, 8f, new Color(0, 0, 0, 100).getRGB());
        // 上圆下直的深色叠加（Southside 双半径圆角）
        TargetHudUtil.roundedRectVaried(x, cy, w, h, new Color(0, 0, 0, 80).getRGB(),
                10f, 10f, 0.01f, 0.01f);
        TargetHudUtil.text(text, x + pad, cy + pad + th / 2f, TargetHudUtil.ACCENT, size, TargetHudUtil.SEMIBOLD);
    }
}
