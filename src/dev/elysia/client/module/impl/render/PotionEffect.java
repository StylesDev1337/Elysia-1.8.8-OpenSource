package dev.elysia.client.module.impl.render;

import cc.polyfrost.oneconfig.renderer.font.Font;
import cc.polyfrost.oneconfig.renderer.font.Fonts;
import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.Render2DEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.DefaultOpen;
import dev.elysia.client.module.Module;
import dev.elysia.client.nvg.render.RenderUtil;
import net.minecraft.client.resources.I18n;
import net.minecraft.potion.Potion;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * PotionEffect：从 HUD 拆出的药水效果显示，右下角 Build 信息上方逐行绘制。
 */
@DefaultOpen
public class PotionEffect extends Module {
    public static final PotionEffect INSTANCE = new PotionEffect();

    // 药水颜色覆盖表
    private static final Map<Integer, Integer> COLOR_OVERRIDES = new HashMap<>();

    private static final float P_SIZE = 9.5f;
    private static final float P_LINE_HEIGHT = 12f;
    private static final float P_MARGIN_RIGHT = 0f;
    private static final float P_MARGIN_BOTTOM = 0f;

    static {
        COLOR_OVERRIDES.put(Potion.nightVision.getId(), 0xFFB07CFF);
        COLOR_OVERRIDES.put(Potion.fireResistance.getId(), 0xFFFF9E3D);
        COLOR_OVERRIDES.put(Potion.moveSpeed.getId(), 0xFF4FC3F7);
        COLOR_OVERRIDES.put(Potion.digSpeed.getId(), 0xFFFFD54F);
        COLOR_OVERRIDES.put(Potion.damageBoost.getId(), 0xFFFF6B6B);
        COLOR_OVERRIDES.put(Potion.regeneration.getId(), 0xFFFF8AD1);
        COLOR_OVERRIDES.put(Potion.resistance.getId(), 0xFFB0BEC5);
        COLOR_OVERRIDES.put(Potion.waterBreathing.getId(), 0xFF26D0CE);
        COLOR_OVERRIDES.put(Potion.invisibility.getId(), 0xFFCFD8DC);
        COLOR_OVERRIDES.put(Potion.absorption.getId(), 0xFFFFC107);
        COLOR_OVERRIDES.put(Potion.healthBoost.getId(), 0xFFFF8A65);
        COLOR_OVERRIDES.put(Potion.jump.getId(), 0xFF81C784);

        COLOR_OVERRIDES.put(Potion.moveSlowdown.getId(), 0xFF78909C);
        COLOR_OVERRIDES.put(Potion.digSlowdown.getId(), 0xFF9575CD);
        COLOR_OVERRIDES.put(Potion.weakness.getId(), 0xFFE57373);
        COLOR_OVERRIDES.put(Potion.poison.getId(), 0xFF66BB6A);
        COLOR_OVERRIDES.put(Potion.wither.getId(), 0xFF455A64);
        COLOR_OVERRIDES.put(Potion.blindness.getId(), 0xFF5C6BC0);
        COLOR_OVERRIDES.put(Potion.hunger.getId(), 0xFF8D6E63);
        COLOR_OVERRIDES.put(Potion.confusion.getId(), 0xFFBA68C8);
    }

    protected PotionEffect() {
        super("PotionEffect", Category.RENDER);
        initialize();
    }

    @Event
    public void onRender(Render2DEvent e) {
        if (mc.thePlayer == null) return;
        if (!isEnabled()) return;
        drawPotion(e);
    }

    private void drawPotion(Render2DEvent e) {
        Collection<net.minecraft.potion.PotionEffect> activeEffects = mc.thePlayer.getActivePotionEffects();
        if (activeEffects.isEmpty()) return;

        float right = e.getSr().getScaledWidth() - P_MARGIN_RIGHT;
        // 预留 HUD 最底下的 Build 信息一行，药水从它上方开始排
        float currentY = e.getSr().getScaledHeight() - P_MARGIN_BOTTOM - P_LINE_HEIGHT;
        Font font = Fonts.SPACE_GROTESK_MEDIUM;

        List<net.minecraft.potion.PotionEffect> sorted = activeEffects.stream()
                .sorted(Comparator.comparingInt(net.minecraft.potion.PotionEffect::getAmplifier).reversed())
                .collect(Collectors.toList());

        for (net.minecraft.potion.PotionEffect effect : sorted) {
            Potion potion = Potion.potionTypes[effect.getPotionID()];
            if (potion == null) continue;

            String name = buildPotionName(potion, effect);
            String duration = formatDuration(effect.getDuration());
            String text = name + " " + duration;

            int potionColor = getPotionColor(potion);
            float textW = RenderUtil.getStringWidth(text, P_SIZE, font);

            currentY -= P_LINE_HEIGHT;
            RenderUtil.drawString(text, right - textW, currentY, potionColor, P_SIZE, font, true);
        }
    }

    private String buildPotionName(Potion potion, net.minecraft.potion.PotionEffect effect) {
        String base = I18n.format(potion.getName());
        int amp = effect.getAmplifier() + 1;
        if (amp <= 1) return base;
        return base + " " + toRoman(amp);
    }

    private int getPotionColor(Potion potion) {
        Integer override = COLOR_OVERRIDES.get(potion.getId());
        if (override != null) return override;

        int rgb = potion.getLiquidColor() & 0xFFFFFF;
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        if (r + g + b < 180) {
            r = Math.min(255, r + 80);
            g = Math.min(255, g + 80);
            b = Math.min(255, b + 80);
        }
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private String toRoman(int n) {
        switch (n) {
            case 1: return "I";
            case 2: return "II";
            case 3: return "III";
            case 4: return "IV";
            case 5: return "V";
            default: return String.valueOf(n);
        }
    }

    private String formatDuration(int ticks) {
        int sec = ticks / 20;
        int m = sec / 60;
        int s = sec % 60;
        return String.format("%02d:%02d", m, s);
    }
}
