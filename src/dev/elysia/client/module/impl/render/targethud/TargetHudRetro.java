package dev.elysia.client.module.impl.render.targethud;

import dev.elysia.client.module.impl.render.HUD;
import dev.elysia.client.nvg.render.RenderUtil;
import dev.elysia.client.util.client.SmoothFloat;

import java.awt.Color;

/**
 * Mode "Retro" —— 左侧头像 + 右侧信息，主目标时整体着色高亮
 * （Southside TargetHudModern）。宽度随文本自适应，最小 197.5。
 */
public final class TargetHudRetro extends TargetHudStyle {

    public final SmoothFloat highlightAnim = new SmoothFloat(0f, 10f);

    private static final float H = 62.5f;

    @Override
    public void draw(float x, float y, boolean main) {
        float oy = offsetAnimation.get();
        if (oy <= -H) return;
        float cy = y + oy;

        String name = player != null ? player.getName() : "";
        String health = String.format("Health: %.1f /  %.1f",
                player != null ? player.getHealth() : 0f,
                player != null ? player.getMaxHealth() : 20f);

        float w = Math.max(
                Math.max(TargetHudUtil.textWidth(health, 14f, TargetHudUtil.MONO) + 80f,
                        TargetHudUtil.textWidth(name, 18f, TargetHudUtil.SEMIBOLD) + 80f),
                197.5f);
        float barW = w * healthAnimation.get();
        float th = TargetHudUtil.textHeight(13f, TargetHudUtil.SEMIBOLD);
        float midY = (H - 30f) / 2f + th / 2f;

        if (main) highlightAnim.set(1f);
        else highlightAnim.update(0f);
        int overlay = main
                ? 0xC8FFFFFF
                : new Color(255, 255, 255, 140 + (int) (60f * highlightAnim.get())).getRGB();

        // 毛玻璃底 + 血量填充高亮（两个 scissor 区域分别画两层）
        blurBackground(x, cy, w, H, 9f, HUD.panelBg());   // 主题底色：Dark 10% 黑 / Light 10% 白 + blur

        RenderUtil.enableScissor(x + barW, cy, w - barW, H);
        RenderUtil.drawRoundedRect(x, cy, w, H, 9f, HUD.panelBg());
        TargetHudUtil.text(name, x + 60f, cy + midY, -1, 18f, TargetHudUtil.SEMIBOLD);
        TargetHudUtil.text(health, x + 60f, cy + midY + th / 2f + 7.5f, -1, 14f, TargetHudUtil.MONO);
        RenderUtil.disableScissor();

        RenderUtil.enableScissor(x, cy, barW, H);
        RenderUtil.drawRoundedRect(x, cy, w, H, 9f, overlay);
        TargetHudUtil.text(name, x + 60f, cy + midY, 0xFF000000, 18f, TargetHudUtil.SEMIBOLD);
        TargetHudUtil.text(health, x + 60f, cy + midY + th / 2f + 7.5f, 0xFF000000, 14f, TargetHudUtil.MONO);
        RenderUtil.disableScissor();

        // 头像（Southside 是 40x40 带边框全身像，此处用头像替代）
        TargetHudUtil.drawFace(player, x + 12f, cy + 12f, 40f);

        updateHealth();
    }
}
