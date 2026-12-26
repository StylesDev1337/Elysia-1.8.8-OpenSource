package dev.elysia.client.module.impl.render.targethud;

import dev.elysia.client.module.impl.render.HUD;
import dev.elysia.client.nvg.NanoVGHelper;
import dev.elysia.client.nvg.render.RenderUtil;
import dev.elysia.client.util.client.SmoothFloat;
import net.minecraft.client.Minecraft;

/**
 * Mode "Glass" —— 毛玻璃拟态卡片。
 *
 * <p>圆角模糊背景 + 半透明叠色 + 左侧血量竖条 + 头像 + 名字/血量/距离 +
 * 渐变血条。blur 不可用时自动回退为加深的纯色底。
 */
public final class TargetHudGlass extends TargetHudStyle {

    private static final float W = 205f;
    private static final float H = 54f;
    private static final float R = 10f;

    private static final Minecraft mc = Minecraft.getMinecraft();

    private final SmoothFloat accentPulse = new SmoothFloat(0f, 4f);

    @Override
    public void draw(float x, float y, boolean main) {
        float oy = offsetAnimation.get();
        if (oy <= -H) return;
        float cy = y + oy;

        updateHealth();
        float pct = healthAnimation.get();
        int hColor = TargetHudUtil.healthColor(pct);

        // ---- 背景：毛玻璃 + 深色叠色 ----
        blurBackground(x, cy, W, H, R, HUD.panelBg());   // 主题底色：Dark 10% 黑 / Light 10% 白 + blur

        // 顶部微高光（玻璃反光）
        RenderUtil.drawGradientRoundedRect(x, cy, W, H * 0.45f,
                0x0CFFFFFF, 0x00FFFFFF, R, NanoVGHelper.GradientDirection.DOWN);

        // 细描边（玻璃边缘）
        RenderUtil.drawHollowRoundRect(x, cy, W, H, HUD.tint(0x1A), R, 1f);

//        // ---- 左侧血量竖条 ----
//        accentPulse.update(pct < 0.3f ? 1f : 0f);
//        int pulseAlpha = 0xC0 + (int) (0x30 * accentPulse.get() *
//                (0.5f + 0.5f * Math.sin(System.currentTimeMillis() / 180.0)));
//        int accent = (Math.min(255, pulseAlpha) << 24) | (hColor & 0xFFFFFF);
//        RenderUtil.drawRoundedRectVaried(x, cy, 3.5f, H, accent,
//                R, 0f, 0f, R);

        // ---- 头像 ----
        TargetHudUtil.drawFace(player, x + 12f, cy + 10f, 32f);

        // ---- 右侧信息 ----
        float tx = x + 52f;
        float rightPad = 12f;
        float rightX = x + W - rightPad;

        // 名字
        String name = player != null ? player.getName() : "";
        float nameFs = 11.5f;
        String hpText = player != null
                ? String.format("%.1f / %.1f", player.getHealth(), player.getMaxHealth())
                : "0 / 20";
        float hpW = TargetHudUtil.textWidth(hpText, 9.5f, TargetHudUtil.MONO);
        float nameMax = rightX - hpW - 10f - tx;
        TargetHudUtil.text(TargetHudUtil.truncate(name, nameFs, TargetHudUtil.SEMIBOLD, nameMax),
                tx, cy + 14f, -1, nameFs, TargetHudUtil.SEMIBOLD);

        // 血量数值（右对齐，等宽字体）
        TargetHudUtil.text(hpText, rightX - hpW, cy + 14f, hColor, 9.5f, TargetHudUtil.MONO);

        // 距离
        String dist = "";
        if (player != null && mc.thePlayer != null) {
            float d = mc.thePlayer.getDistanceToEntity(player);
            dist = String.format("%.1fm", d);
        }
        TargetHudUtil.text(dist, tx, cy + 27f, 0x90FFFFFF, 8.5f, TargetHudUtil.MONO);

        // 护甲（右对齐）
        String armor = player != null ? "Armor " + player.getTotalArmorValue() : "";
        float armorW = TargetHudUtil.textWidth(armor, 8.5f, TargetHudUtil.MONO);
        TargetHudUtil.text(armor, rightX - armorW, cy + 27f, 0x90FFFFFF, 8.5f, TargetHudUtil.MONO);

        // ---- 血条 ----
        float barX = tx;
        float barY = cy + 36f;
        float barW = rightX - tx;
        float barH = 5f;

        RenderUtil.drawRoundedRect(barX, barY, barW, barH, barH / 2f, 0x40000000);
        float fill = barW * pct;
        if (fill > 0.5f) {
            int hColorBright = brighten(hColor, 40);
            RenderUtil.drawGradientRoundedRect(barX, barY, fill, barH,
                    RenderUtil.rainbowVivid(), RenderUtil.rainbowSoft(), barH / 2f, NanoVGHelper.GradientDirection.RIGHT);
        }

        // 主目标：底部细高光线
        if (main) {
            RenderUtil.drawRoundedRect(x + R, cy + H - 1.5f, W - 2 * R, 1f, 0.5f, 0x50FFFFFF);
        }
    }

    /** 把颜色的 RGB 通道整体提亮 delta（不超过 255）。 */
    private static int brighten(int color, int delta) {
        int a = color >>> 24;
        int r = Math.min(255, ((color >> 16) & 0xFF) + delta);
        int g = Math.min(255, ((color >> 8) & 0xFF) + delta);
        int b = Math.min(255, (color & 0xFF) + delta);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
