package dev.elysia.client.module.impl.render.targethud;

import dev.elysia.client.module.impl.render.HUD;
import dev.elysia.client.nvg.render.RenderUtil;
import dev.elysia.client.util.client.SmoothFloat;

/**
 * Mode "Southside"（签名样式）—— 小卡片 + 格挡率信息条
 * （Southside TargetHudBlockRate）。1.8.9 没有盾牌，格挡判定用剑右键。
 */
public final class TargetHudSouthside extends TargetHudStyle {

    private static final float W = 120f;
    private static final float H = 28f;
    private static final float INFO_H = 12f;
    private static final long HISTORY_MASK = 1048575L; // 20 bit

    public final SmoothFloat healthAnim = new SmoothFloat(1f, 3f);
    private long blockHistory;

    @Override
    public void draw(float x, float y, boolean main) {
        float oy = offsetAnimation.get();
        if (oy < -50f) return;
        float cy = y + oy;

        TargetHudUtil.drawFace(player, x + 5f, cy + 2f, 24f);

        blurBackground(x, cy, W, H, 3f, HUD.panelBg());   // 主题底色：Dark 10% 黑 / Light 10% 白 + blur
        float infoY = cy + H + 2f;
        blurBackground(x, infoY, W, INFO_H, 3f, HUD.panelBg());

        float pad = 6f;
        float fsName = 9f;
        String name = player != null ? player.getName() : "";
        String shown = TargetHudUtil.truncate(name, fsName, TargetHudUtil.SEMIBOLD, W - 41f);
        float tx = x + 35f;
        float nameW = W - 41f;
        float ty = cy + 4f + 5.5f;
        TargetHudUtil.text(shown, tx, ty, -1, fsName, TargetHudUtil.SEMIBOLD);

        // 血条
        updateHealth();
        float barY = cy + 19f;
        float barH = 2.5f;
        RenderUtil.drawRoundedRect(tx, barY, nameW, barH, barH / 2f, 0xC8282828);
        float fill = nameW * healthAnimation.get();
        if (fill > 0f) {
            RenderUtil.drawRoundedRect(tx, barY, fill, barH, barH / 2f, -1);
        }

        // 信息条：Health + Block Rate
        if (player != null) {
            updateBlockRate();
            String info = String.format("Health: %.1f  Block Rate: %d%%",
                    player.getHealth(), blockRate());
            TargetHudUtil.text(info, x + pad, infoY + (INFO_H - 8f) / 2f + 4f,
                    0xFFDCDCDC, 8f, TargetHudUtil.MONO);
        }
    }

    private void updateBlockRate() {
        boolean blocking = TargetHudUtil.isBlockingWithSword(player);
        blockHistory = (blockHistory << 1 | (blocking ? 1L : 0L)) & HISTORY_MASK;
    }

    /** 最近 20 tick 内格挡比例（%）。 */
    private int blockRate() {
        return Math.min(100, Math.round(Long.bitCount(blockHistory) / 20f * 100f));
    }
}
