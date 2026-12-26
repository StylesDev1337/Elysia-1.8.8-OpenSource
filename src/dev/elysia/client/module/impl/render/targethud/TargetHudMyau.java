package dev.elysia.client.module.impl.render.targethud;

import dev.elysia.client.module.impl.render.HUD;
import dev.elysia.client.nvg.render.RenderUtil;
import dev.elysia.client.util.client.SmoothFloat;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;

import java.util.Locale;

/**
 * Mode "Myau" —— 移植自 Myau 的 TargetHUD。
 *
 * <p>原版（裸 GL + MC 位图字体）改成纯 NanoVG 绘制：
 * <ul>
 *   <li>背景：{@link #blurBackground}（毛玻璃 + 25% 透明黑底）；</li>
 *   <li>无 outline；</li>
 *   <li>带 dropshadow；</li>
 *   <li>头像 / 文字 / 血条 / 指示器全用 NanoVG。</li>
 * </ul>
 *
 * <p>布局（本地坐标，不乘 HUD Scale）：
 * <pre>
 *   卡片 (0,0)-(W,H)
 *   ├ 头像 23×23（左上）
 *   ├ 名字（头像右侧，第一行）
 *   ├ 血量文本（头像右侧，第二行）
 *   ├ 指示器 D/W/L（右上）
 *   ├ 血量差 +x.x（右下）
 *   └ 底部血条（头像右侧起）
 * </pre>
 */
public final class TargetHudMyau extends TargetHudStyle {

    // ---- 布局常量 ----
    private static final float CARD_W = 148f;
    private static final float CARD_H = 27f;
    private static final float RADIUS = 4f;
    private static final float HEAD = 23f;
    private static final float HEAD_PAD = 2f;
    private static final float TEXT_PAD = 2f;

    private static final float NAME_SIZE = 9f;
    private static final float HEALTH_SIZE = 8f;
    private static final float INDICATOR_SIZE = 8f;
    private static final float BAR_H = 3f;

    // ---- 状态 ----
    private EntityLivingBase lastTarget;
    /** 血条比例平滑值：每帧指数逼近目标血量，不反向插值、不周期性重置。 */
    private final SmoothFloat healthRatioAnim = new SmoothFloat(1f, 10f);

    @Override
    public void draw(float x, float y, boolean main) {
        float oy = offsetAnimation.get();
        if (oy <= -CARD_H) return;
        float cy = y + oy;

        EntityLivingBase ent = this.player;
        if (ent == null) return;

        float heal = ent.getHealth() / 2f + ent.getAbsorptionAmount() / 2f;
        float max = Math.max(1f, ent.getMaxHealth() / 2f);
        float targetRatio = clamp01Local(heal / max);

        // 目标切换 → 直接就位，避免继承上个目标的血条造成闪烁
        if (ent != lastTarget) {
            lastTarget = ent;
            healthRatioAnim.reset(targetRatio);
        } else {
            healthRatioAnim.update(targetRatio);
        }
        float healthRatio = clamp01Local(healthRatioAnim.get());

        // 玩家血量（用于对比 D/W/L 和差值）
        float playerHealth = mc.thePlayer != null
                ? (mc.thePlayer.getHealth() + mc.thePlayer.getAbsorptionAmount()) / 2f : heal;
        float deltaRatio = clamp01Local((playerHealth - heal + 1f) / 2f);

        // 颜色
        int targetColor = targetColor(ent);
        int barColor = "DEFAULT".equals(getColorMode())
                ? healthBarColor(healthRatio)
                : targetColor;
        int deltaColor = healthBarColor(deltaRatio);

        // 文案
        String name = ent.getName();
        // NanoVG 不一定有 ❤ 字形，统一用 "HP"
        String healthText = String.format(Locale.ROOT, "%.1f HP", heal);
        String statusText = heal == playerHealth ? "D" : (heal < playerHealth ? "W" : "L");
        String diffText = heal == playerHealth ? "0.0"
                : String.format(Locale.ROOT, "%+.1f", playerHealth - heal);

        // 头像偏移
        float headOffset = (player instanceof AbstractClientPlayer) ? HEAD + 3f : 0f;

        // 卡片宽度：头像 + 名字/血量文本 + 指示器
        float nameW = TargetHudUtil.textWidth(name, NAME_SIZE, TargetHudUtil.REGULAR);
        float healthW = TargetHudUtil.textWidth(healthText, HEALTH_SIZE, TargetHudUtil.REGULAR);
        float indW = TargetHudUtil.textWidth(statusText, INDICATOR_SIZE, TargetHudUtil.SEMIBOLD);
        float diffW = TargetHudUtil.textWidth(diffText, HEALTH_SIZE, TargetHudUtil.REGULAR);
        float contentW = Math.max(nameW + 3f + indW, healthW + 3f + diffW);
        float cardW = Math.max(CARD_W, headOffset + contentW + 8f);
        float cardH = CARD_H;

        // 背景：先阴影，再 blur + 25% 透明黑（GL 队列先于 NVG 帧执行，阴影不会盖住卡片）
        RenderUtil.drawDropShadow(x, cy, cardW, cardH, 3f, 1.5f, RADIUS, 0x40000000);
        blurBackground(x, cy, cardW, cardH, RADIUS, HUD.panelBg());   // 主题底色：Dark 10% 黑 / Light 10% 白 + blur

        // 头像
        if (player instanceof AbstractClientPlayer) {
            TargetHudUtil.drawFace((AbstractClientPlayer) player,
                    x + HEAD_PAD, cy + HEAD_PAD, HEAD);
        }

        // 名字（第一行）
        TargetHudUtil.text(TargetHudUtil.truncate(name, NAME_SIZE, TargetHudUtil.REGULAR,
                        cardW - headOffset - 8f),
                x + headOffset + TEXT_PAD, cy + 5f,
                -1, NAME_SIZE, TargetHudUtil.REGULAR);

        // 血量文本（第二行）
        TargetHudUtil.text(healthText,
                x + headOffset + TEXT_PAD, cy + 14f,
                0xFFFFFFFF, HEALTH_SIZE, TargetHudUtil.REGULAR);

        // 指示器（右上，D/W/L）
        TargetHudUtil.text(statusText,
                x + cardW - 2f - indW, cy + 5f,
                deltaColor, INDICATOR_SIZE, TargetHudUtil.SEMIBOLD);

        // 血量差（右下）
        TargetHudUtil.text(diffText,
                x + cardW - 2f - diffW, cy + 14f,
                RenderUtil.darker(deltaColor, 0.8f), HEALTH_SIZE, TargetHudUtil.REGULAR);

        // 底部血条：从头像右侧起
        float barX = x + headOffset + TEXT_PAD;
        float barY = cy + cardH - BAR_H - 1f;
        float barW = cardW - headOffset - TEXT_PAD * 2f;

        int accent = HUD.accentColor();

        RenderUtil.drawRoundedRect(barX, barY, barW, BAR_H, BAR_H / 2f,
                RenderUtil.withAlpha(RenderUtil.darker(accent, 0.35f), 1f));
        if (healthRatio > 0f) {
            float fillW = barW * healthRatio;
            RenderUtil.drawRoundedRect(barX, barY, fillW, BAR_H,
                    Math.min(BAR_H / 2f, fillW / 2f), accent);
        }
    }

    // ============================================================
    //  颜色
    // ============================================================

    private String getColorMode() {
        // 若你的 TargetHUD 模块有 color 模式属性，这里读它
        // 没有就默认 DEFAULT（按血量变色）
        return "DEFAULT";
    }

    private static final float[] COLOR_STOPS = {0f, 0.10f, 0.25f, 0.50f, 0.75f};
    private static final int[] COLOR_STEPS = {
            0xFFFF5555, 0xFFFF9E3D, 0xFFFFD54F, 0xFFB0E057, 0xFF55FF55
    };

    /** 血量条颜色：红 → 橙 → 黄 → 黄绿 → 绿，色标间线性插值，避免阈值处跳色。 */
    private static int healthBarColor(float ratio) {
        float r = clamp01Local(ratio);
        int i = 0;
        while (i < COLOR_STOPS.length - 2 && r > COLOR_STOPS[i + 1]) i++;
        float span = COLOR_STOPS[i + 1] - COLOR_STOPS[i];
        float t = span > 0f ? clamp01Local((r - COLOR_STOPS[i]) / span) : 0f;
        int c1 = COLOR_STEPS[i], c2 = COLOR_STEPS[i + 1];
        int cr = blendChannel(c1, c2, 16, t);
        int cg = blendChannel(c1, c2, 8, t);
        int cb = blendChannel(c1, c2, 0, t);
        return 0xFF000000 | (cr << 16) | (cg << 8) | cb;
    }

    private static int blendChannel(int c1, int c2, int shift, float t) {
        int a = (c1 >> shift) & 0xFF;
        int b = (c2 >> shift) & 0xFF;
        return (int) (a + (b - a) * t);
    }

    /** 目标颜色：玩家 → 队伍色 / HUD 色；非玩家 → 白。 */
    private static int targetColor(EntityLivingBase ent) {
        if (!(ent instanceof EntityPlayer)) return 0xFFFFFFFF;
        // 如果你的 Target 工具能拿到队伍色，这里读；没有就白
        return 0xFFFFFFFF;
    }

    /**
     * 卡片实际宽度：随名字 / 血量 / 指示器文本自适应，不小于 CARD_W。
     * 供 {@link dev.elysia.client.gui.hud.impl.TargetHudElement#measure()} 使用。
     */
    public float cardWidth() {
        if (player == null) return CARD_W;

        String name = player.getName();
        float heal = player.getHealth() / 2f + player.getAbsorptionAmount() / 2f;
        float playerHealth = (mc.thePlayer != null
                ? mc.thePlayer.getHealth() + mc.thePlayer.getAbsorptionAmount() : 0f) / 2f;

        String healthText = String.format(Locale.ROOT, "%.1f HP", heal);
        String statusText = heal == playerHealth ? "D" : (heal < playerHealth ? "W" : "L");
        String diffText = heal == playerHealth ? "0.0"
                : String.format(Locale.ROOT, "%+.1f", playerHealth - heal);

        float headOffset = (player instanceof AbstractClientPlayer) ? HEAD + 3f : 0f;

        float nameW = TargetHudUtil.textWidth(name, NAME_SIZE, TargetHudUtil.REGULAR);
        float healthW = TargetHudUtil.textWidth(healthText, HEALTH_SIZE, TargetHudUtil.REGULAR);
        float indW = TargetHudUtil.textWidth(statusText, INDICATOR_SIZE, TargetHudUtil.SEMIBOLD);
        float diffW = TargetHudUtil.textWidth(diffText, HEALTH_SIZE, TargetHudUtil.REGULAR);

        float contentW = Math.max(nameW + 3f + indW, healthW + 3f + diffW);
        return Math.max(CARD_W, headOffset + contentW + 8f);
    }

    // ============================================================
    //  工具
    // ============================================================

    private static float clamp01Local(float v) {
        return v < 0f ? 0f : Math.min(v, 1f);
    }

}