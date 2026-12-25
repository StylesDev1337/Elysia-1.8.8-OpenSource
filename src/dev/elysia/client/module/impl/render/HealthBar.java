package dev.elysia.client.module.impl.render;

import cc.polyfrost.oneconfig.renderer.font.Font;
import cc.polyfrost.oneconfig.renderer.font.Fonts;
import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.Render2DEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.DefaultOpen;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.module.setting.Switch;
import dev.elysia.client.nvg.render.RenderUtil;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.potion.Potion;
import net.minecraft.util.MathHelper;

/**
 * 现代血条 / 饥饿条 —— 用 NanoVG 把原版的爱心/鸡腿图标重画成圆角进度条。
 *
 * <p>启用后：
 * <ul>
 *   <li>{@link #shouldHideVanilla()} 让 {@code GuiIngame.renderPlayerStats} 跳过原版血条与饥饿条；</li>
 *   <li>在 {@link Render2DEvent} 里用 {@link RenderUtil} 画两条带平滑动画的渐变进度条。</li>
 * </ul>
 *
 * <p>血条：普通状态红→粉渐变；中毒/凋零切换色系；absorption（金苹果吸收）叠加金色段。
 * 饥饿条：黄→橙渐变；饱和度过载（饥饿效果）时发光抖动。
 */
public class HealthBar extends Module {

    public static final HealthBar INSTANCE = new HealthBar();

    // ---- 外观设置 ----
    public final Slider barWidth = new Slider("Width", 182f, 80f, 320f, 1f);
    public final Slider barHeight = new Slider("Height", 10f, 5f, 24f, 0.5f);
    public final Slider gap = new Slider("Gap", 8f, 0f, 40f, 1f);
    public final Slider radius = new Slider("Radius", 4f, 0f, 12f, 0.5f);
    public final Switch showNumbers = new Switch("Show Numbers", true);
    public final Switch smooth = new Switch("Smooth Animation", true);

    // 颜色（ARGB）
    public final cc.polyfrost.oneconfig.config.options.impl.Color healthColor =
            new cc.polyfrost.oneconfig.config.options.impl.Color(
                    "Health Color", true,
                    new cc.polyfrost.oneconfig.config.core.OneColor(255, 70, 90, 255));
    public final cc.polyfrost.oneconfig.config.options.impl.Color healthColor2 =
            new cc.polyfrost.oneconfig.config.options.impl.Color(
                    "Health Color 2", true,
                    new cc.polyfrost.oneconfig.config.core.OneColor(255, 140, 120, 255));
    public final cc.polyfrost.oneconfig.config.options.impl.Color foodColor =
            new cc.polyfrost.oneconfig.config.options.impl.Color(
                    "Food Color", true,
                    new cc.polyfrost.oneconfig.config.core.OneColor(255, 193, 60, 255));
    public final cc.polyfrost.oneconfig.config.options.impl.Color foodColor2 =
            new cc.polyfrost.oneconfig.config.options.impl.Color(
                    "Food Color 2", true,
                    new cc.polyfrost.oneconfig.config.core.OneColor(255, 140, 40, 255));

    private static final int SLOT_BG = 0x99000000;      // 槽底：60% 黑
    private static final int ABSORB_COLOR = 0xFFFFD54F; // 吸收：金
    private static final int LOW_HP_COLOR = 0xFFFF3B30; // 低血量：亮红

    private static final Font TEXT_FONT = Fonts.SPACE_GROTESK_MEDIUM;
    private static final float TEXT_SIZE = 9f;

    // 平滑动画状态（0..1）
    private float hpAnim = -1f;
    private float absorbAnim = 0f;
    private float foodAnim = -1f;

    protected HealthBar() {
        super("HealthBar", Category.RENDER);
        initialize();
    }

    /** GuiIngame 调用：启用时隐藏原版血条 / 饥饿条。 */
    public static boolean shouldHideVanilla() {
        return INSTANCE.isEnabled();
    }

    @Event
    public void onRender(Render2DEvent e) {
        if (!isEnabled()) return;
        EntityPlayerSP p = mc.thePlayer;
        if (p == null || mc.theWorld == null) return;
        if (mc.playerController == null || !mc.playerController.shouldDrawHUD()) return;

        float srW = e.getSr().getScaledWidth();
        float srH = e.getSr().getScaledHeight();

        // 真实数值
        IAttributeInstance attr = p.getEntityAttribute(SharedMonsterAttributes.maxHealth);
        float maxHp = attr == null ? 20f : (float) attr.getAttributeValue();
        float hp = p.getHealth();
        float absorb = p.getAbsorptionAmount();
        float maxFood = 20f;
        float food = p.getFoodStats().getFoodLevel();

        float hpRatio = maxHp > 0 ? MathHelper.clamp_float(hp / maxHp, 0f, 1f) : 0f;
        float absorbRatio = maxHp > 0 ? MathHelper.clamp_float(absorb / maxHp, 0f, 2f) : 0f;
        float foodRatio = MathHelper.clamp_float(food / maxFood, 0f, 1f);

        // 平滑追逐
        float t = smooth.isEnabled() ? 0.18f : 1f;
        if (hpAnim < 0f) hpAnim = hpRatio;
        if (foodAnim < 0f) foodAnim = foodRatio;
        hpAnim += (hpRatio - hpAnim) * t;
        absorbAnim += (absorbRatio - absorbAnim) * t;
        foodAnim += (foodRatio - foodAnim) * t;

        float w = barWidth.getValue();
        float h = barHeight.getValue();
        float g = gap.getValue();
        float r = radius.getValue();

        float totalW = w * 2f + g;
        float centerX = srW / 2f;
        float leftX = centerX - totalW / 2f;
        float rightX = leftX + w + g;
        float y = srH - h - 12f;

        // 血条（左）
        int hc1 = healthColor.getValue().getRGB();
        int hc2 = healthColor2.getValue().getRGB();
        if (hp <= maxHp * 0.25f) {
            hc1 = LOW_HP_COLOR;
        }
        boolean poison = p.isPotionActive(Potion.poison);
        boolean wither = p.isPotionActive(Potion.wither);
        if (poison) {
            hc1 = 0xFF66BB6A; hc2 = 0xFF2E7D32;
        } else if (wither) {
            hc1 = 0xFF616161; hc2 = 0xFF212121;
        }
        drawBar(leftX, y, w, h, r, hpAnim, hc1, hc2,
                showNumbers.isEnabled() ? formatHp(hp, absorb) : null);

        // 吸收叠加段（金色，从右往左覆盖在血条上）
        if (absorbAnim > 0.001f) {
            float aw = Math.min(w, w * absorbAnim);
            RenderUtil.drawRoundedRect(leftX + w - aw, y, aw, h, r, ABSORB_COLOR);
        }

        // 饥饿条（右）
        boolean hunger = p.isPotionActive(Potion.hunger);
        int fc1 = foodColor.getValue().getRGB();
        int fc2 = foodColor2.getValue().getRGB();
        if (hunger) {
            fc1 = 0xFF8D6E63; fc2 = 0xFF4E342E;
        }
        drawBar(rightX, y, w, h, r, foodAnim, fc1, fc2,
                showNumbers.isEnabled() ? Integer.toString((int) food) : null);
    }

    /** 画一条进度条：圆角槽 + 水平渐变填充 + 居中数值。 */
    private void drawBar(float x, float y, float w, float h, float r,
                         float ratio, int c1, int c2, String text) {
        // 槽底
        RenderUtil.drawRoundedRect(x, y, w, h, r, SLOT_BG);
        // 填充（裁剪出进度宽度，保持右端圆角跟随进度条本身）
        float fillW = w * MathHelper.clamp_float(ratio, 0f, 1f);
        if (fillW > 0.5f) {
            float fillR = Math.min(r, fillW / 2f);
            RenderUtil.drawRoundedRect(x, y, fillW, h, fillR, c1);
            // 渐变叠一层：从填充色的 c1 到 c2（用一个略窄的高亮层近似横向渐变）
            RenderUtil.drawHorizontalGradient(x, y, fillW, h, c1, c2);
        }
        // 数值
        if (text != null && !text.isEmpty()) {
            float tw = RenderUtil.getStringWidth(text, TEXT_SIZE, TEXT_FONT);
            float tx = x + (w - tw) / 2f;
            float ty = y + (h - RenderUtil.getTextHeight(TEXT_SIZE, TEXT_FONT)) / 2f;
            RenderUtil.drawString(text, tx, ty, 0xFFFFFFFF, TEXT_SIZE, TEXT_FONT, true);
        }
    }

    private static String formatHp(float hp, float absorb) {
        int v = MathHelper.ceiling_float_int(hp);
        if (absorb > 0f) {
            return v + "+" + MathHelper.ceiling_float_int(absorb);
        }
        return Integer.toString(v);
    }
}
