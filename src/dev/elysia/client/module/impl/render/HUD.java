package dev.elysia.client.module.impl.render;

import cc.polyfrost.oneconfig.config.core.OneColor;
import cc.polyfrost.oneconfig.internal.assets.SVGs;
import dev.elysia.client.ElysiaClient;
import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.Render2DEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.DefaultOpen;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.ModuleManager;
import dev.elysia.client.module.impl.render.arraylist.ArraylistRenderer;
import dev.elysia.client.module.setting.Dropdown;
import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.module.setting.Switch;
import cc.polyfrost.oneconfig.renderer.font.Font;
import cc.polyfrost.oneconfig.renderer.font.Fonts;
import dev.elysia.client.nvg.render.RenderUtil;
import dev.elysia.client.util.client.DateUtil;
import net.minecraft.client.resources.I18n;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;

import java.awt.*;
import java.util.*;
import java.util.List;
import java.util.stream.Collectors;

@DefaultOpen
public class HUD extends Module {
    public static final HUD INSTANCE = new HUD();

    // Watermark
    private static final Color color = new Color(255, 255, 255);

    // 药水颜色覆盖表
    private static final Map<Integer, Integer> COLOR_OVERRIDES = new HashMap<>();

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

        // 减益
        COLOR_OVERRIDES.put(Potion.moveSlowdown.getId(), 0xFF78909C);
        COLOR_OVERRIDES.put(Potion.digSlowdown.getId(), 0xFF9575CD);
        COLOR_OVERRIDES.put(Potion.weakness.getId(), 0xFFE57373);
        COLOR_OVERRIDES.put(Potion.poison.getId(), 0xFF66BB6A);
        COLOR_OVERRIDES.put(Potion.wither.getId(), 0xFF455A64);
        COLOR_OVERRIDES.put(Potion.blindness.getId(), 0xFF5C6BC0);
        COLOR_OVERRIDES.put(Potion.hunger.getId(), 0xFF8D6E63);
        COLOR_OVERRIDES.put(Potion.confusion.getId(), 0xFFBA68C8);
    }

    // 药水 HUD 常量（缩小字号并贴边）
    private static final float P_SIZE = 10f;
    private static final float P_LINE_HEIGHT = 11f;
    private static final float P_MARGIN_RIGHT = 0f;
    private static final float P_MARGIN_BOTTOM = 0f;

    // Options
    // Arraylist 样式（全部交给 ArraylistRenderer 读取）
    public final Switch mcFont = new Switch("Arraylist: McFont", false);
    public final Dropdown arrayFont = new Dropdown("Arraylist: Font", "Mono",
            "Mono", "Mono Alt", "Calibri");
    public final Slider arraySize = new Slider("Arraylist: Size", 12f, 8f, 20f, 0.5f);
    public final Switch arrayBackground = new Switch("Arraylist: Background", true);
    public final Dropdown arrayBar = new Dropdown("Arraylist: Bar", "Right", "Left", "Right", "None");
    public final Switch arrayRainbow = new Switch("Arraylist: Rainbow", true);
    public final Slider arrayHue = new Slider("Arraylist: Color Hue", 210f, 0f, 360f, 5f);
    public final Switch arrayLowercase = new Switch("Arraylist: Lowercase", false);

    public final Switch drawWatermark = new Switch("Watermark", true);
    public final Dropdown watermarkMode = new Dropdown("Watermark Mode", "Text", "Text", "SVG");

    public final cc.polyfrost.oneconfig.config.options.impl.Color islandColor =
            new cc.polyfrost.oneconfig.config.options.impl.Color(
                    "Accent Color", true, new OneColor(255, 255 ,255, 255));
    public final Switch rainbow = new Switch("Accent Color Rainbow", false);

    protected HUD() {
        super("HUD", Category.RENDER);
        initialize();
    }

    @Event
    public void onRender(Render2DEvent e) {
        if (mc.thePlayer == null) return;
        if (!isEnabled()) return;
        ArraylistRenderer.render(e);
        drawWatermark();
        drawPotion(e);
    }

    // ============================================================
    //  Watermark
    // ============================================================

    private void drawWatermark() {
        if (!drawWatermark.isEnabled()) return;

        if (watermarkMode.getSelected().equals("SVG")) {
            RenderUtil.drawSvg(SVGs.LOGO, 1, 1, 32, 32, RenderUtil.rainbow());
        } else {
            RenderUtil.drawString("Elysia", 1, 1, color.getRGB(), 15f);
        }
    }

    // ============================================================
    //  药水 + Build 信息（右下角，贴边）
    // ============================================================

    private void drawPotion(Render2DEvent e) {
        float right = e.getSr().getScaledWidth() - P_MARGIN_RIGHT;
        float bottom = e.getSr().getScaledHeight() - P_MARGIN_BOTTOM;
        Font font = Fonts.MINECRAFT_REGULAR;
        float currentY = bottom;

        // 1) 最底下一行：Build 信息
        String buildInfo = ElysiaClient.BUILD_VERSION + " - " + ElysiaClient.VERSION
                + " - " + mc.thePlayer.getName();
        float buildW = RenderUtil.getStringWidth(buildInfo, P_SIZE, font);
        currentY -= P_LINE_HEIGHT;
        RenderUtil.drawString(buildInfo, right - buildW, currentY, 0xFFFFFFFF, P_SIZE, font, false);

        // 2) 药水效果
        Collection<PotionEffect> activeEffects = mc.thePlayer.getActivePotionEffects();
        if (activeEffects.isEmpty()) return;

        List<PotionEffect> sorted = activeEffects.stream()
                .sorted(Comparator.comparingInt(PotionEffect::getAmplifier).reversed())
                .collect(Collectors.toList());

        for (PotionEffect effect : sorted) {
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

    private String buildPotionName(Potion potion, PotionEffect effect) {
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