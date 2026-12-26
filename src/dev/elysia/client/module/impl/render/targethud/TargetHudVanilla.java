package dev.elysia.client.module.impl.render.targethud;

import dev.elysia.client.module.impl.render.HUD;
import dev.elysia.client.nvg.render.RenderUtil;
import dev.elysia.client.util.client.SmoothFloat;

import java.awt.Color;

/**
 * Mode "Vanilla" —— 大卡片（Southside TargetHudCard）。
 * 左侧头像 + Armor/Health 双进度条；主目标高亮 + 左侧竖条。
 */
public final class TargetHudVanilla extends TargetHudStyle {

    public final SmoothFloat highlightAnim = new SmoothFloat(0f, 10f);
    private final SmoothFloat armorAnim = new SmoothFloat(0f, 3f);

    private static final float W = 197.5f;
    private static final float H = 68f;

    @Override
    public void draw(float x, float y, boolean main) {
        float oy = offsetAnimation.get();
        if (oy <= -H) return;
        float cy = y + oy;

        float radius = 7.5f;
        int highlight = main ? 150 : (int) (150f * highlightAnim.get());
        if (!main) highlightAnim.update(0f);
        int hlColor = new Color(255, 255, 255, highlight).getRGB();

        blurBackground(x, cy, W, H, radius, HUD.panelBg());   // 主题底色：Dark 10% 黑 / Light 10% 白 + blur

        // 高亮：裁剪到左侧 4px 竖条区域内画整卡白色叠加
        RenderUtil.enableScissor(x, cy, 4f, H);
        RenderUtil.drawRoundedRect(x, cy, W, H, radius, hlColor);
        RenderUtil.disableScissor();
        // 左边缘细竖条（Southside 用双半径小矩形模拟）
        RenderUtil.drawRoundedRect(x + 3f, cy, 1f, H, 0.5f, hlColor);

        // 头像（Southside 原版是 30x36 全身像，此处用 38 头像替代）
        TargetHudUtil.drawFace(player, x + 14f, cy + 15f, 38f);

        // 名字
        float tx = x + 58f;
        float th = TargetHudUtil.textHeight(13f, TargetHudUtil.SEMIBOLD);
        float ty = cy + 11.25f + th / 2f;
        String name = player != null ? player.getName() : "";
        float nameMaxWidth = x + W - tx;
        TargetHudUtil.text(TargetHudUtil.truncate(name, 13f, TargetHudUtil.SEMIBOLD, nameMaxWidth),
                tx, ty, -1, 13f, TargetHudUtil.SEMIBOLD);

        // Armor / Health 双条
        if (player != null) {
            armorAnim.update(clamp01(player.getTotalArmorValue() / 20f));
            statBar(tx, ty + th / 2f + 7f, 127.5f, "Armor",
                    player.getTotalArmorValue() + " / 20", armorAnim.get(), 0xFF81ADFF);
            statBar(tx, ty + th / 2f + 23f, 127.5f, "Health",
                    round1(player.getHealth()) + " / " + round1(player.getMaxHealth()),
                    healthAnimation.get(), 0xFFF3A600);
        }
        updateHealth();
    }

    private void statBar(float x, float y, float w, String label, String value, float pct, int color) {
        float fs = 8.5f;
        TargetHudUtil.text(label, x, y, 0xFFD6C6FF, fs, TargetHudUtil.REGULAR);
        float vw = TargetHudUtil.textWidth(value, fs, TargetHudUtil.MONO);
        TargetHudUtil.text(value, x + w - vw, y, color, fs, TargetHudUtil.MONO);

        float by = y + 5.5f;
        float bh = 4f;
        RenderUtil.drawRoundedRect(x, by, w, bh, bh / 2f, 0x40FFFFFF);
        float fillW = w * pct;
        if (fillW > 0f) {
            RenderUtil.drawRoundedRect(x, by, fillW, bh, bh / 2f, color);
        }
    }

    private static String round1(float v) {
        return String.valueOf(Math.round(v * 10f) / 10f);
    }
}
