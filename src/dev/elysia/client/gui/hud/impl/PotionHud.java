package dev.elysia.client.gui.hud.impl;

import dev.elysia.client.gui.hud.ModuleHud;
import dev.elysia.client.module.impl.render.HUD;
import dev.elysia.client.module.impl.render.PotionEffect;
import dev.elysia.client.nvg.NanoVGQueue;
import dev.elysia.client.nvg.font.Font;
import dev.elysia.client.nvg.font.Fonts;
import dev.elysia.client.nvg.render.BlurRenderer;
import dev.elysia.client.nvg.render.RenderUtil;
import net.minecraft.client.resources.I18n;
import net.minecraft.potion.Potion;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * PotionEffect HUD —— 药水效果面板。
 *
 * <p>玻璃拟态样式：整块「上亮下暗」渐变圆角面板 + 柔和阴影 + 细描边，
 * 每行 = 药水色柔光圆点 + 名称 + 等级徽章（II / III …）+ 右对齐倒计时，
 * 行间用极细分隔线。Edit HUD 里没有真实效果时会画三行示例，方便定位与缩放。
 */
public class PotionHud extends ModuleHud {

    // ---- 布局（逻辑像素，未乘 Scale） ----
    private static final float FONT_SIZE = 9.5f;
    private static final float BADGE_SIZE = 8f;
    private static final float ROW_H = 15f;
    private static final float PAD_X = 6f;
    private static final float PAD_Y = 5f;
    private static final float DOT_R = 2.5f;
    private static final float DOT_GLOW = 2.5f;
    private static final float GAP_DOT = 7f;    // 色点 → 名称
    private static final float GAP_TEXT = 7f;   // 名称/徽章 → 倒计时
    private static final float BADGE_GAP = 4f;  // 名称 → 徽章
    private static final float BADGE_PAD_X = 4f;
    private static final float BADGE_H = 10f;
    private static final float RADIUS = 5.5f;

    private static final Font FONT = Fonts.SPACE_GROTESK_MEDIUM;
    private static final Font BADGE_FONT = Fonts.SPACE_GROTESK_BOLD;

    // ---- 面板配色 ----
    private static final int PANEL_TOP = 0xE616161F;
    private static final int PANEL_BOTTOM = 0xD20B0B11;
    private static final int PANEL_OUTLINE = 0x26FFFFFF;
    private static final int PANEL_SHADOW = 0x59000000;
    private static final int NAME_COLOR = 0xFFF2F5FA;
    private static final int SEP_COLOR = 0x14FFFFFF;

    // ---- 药水色覆盖表 ----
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

        COLOR_OVERRIDES.put(Potion.moveSlowdown.getId(), 0xFF78909C);
        COLOR_OVERRIDES.put(Potion.digSlowdown.getId(), 0xFF9575CD);
        COLOR_OVERRIDES.put(Potion.weakness.getId(), 0xFFE57373);
        COLOR_OVERRIDES.put(Potion.poison.getId(), 0xFF66BB6A);
        COLOR_OVERRIDES.put(Potion.wither.getId(), 0xFF455A64);
        COLOR_OVERRIDES.put(Potion.blindness.getId(), 0xFF5C6BC0);
        COLOR_OVERRIDES.put(Potion.hunger.getId(), 0xFF8D6E63);
        COLOR_OVERRIDES.put(Potion.confusion.getId(), 0xFFBA68C8);
    }

    private final PotionEffect module;

    public PotionHud(PotionEffect module) {
        super(module, 8); // BOTTOM_RIGHT
        this.module = module;
    }

    // ============================================================
    //  数据
    // ============================================================

    /** 一行：名称 / 等级徽章（可空）/ 倒计时 / 药水色。 */
    private static final class Row {
        final String name;
        final String badge;
        final String duration;
        final int color;

        Row(String name, String badge, String duration, int color) {
            this.name = name;
            this.badge = badge;
            this.duration = duration;
            this.color = color;
        }
    }

    private static List<net.minecraft.potion.PotionEffect> activeSorted() {
        if (mc.thePlayer == null) return null;
        java.util.Collection<net.minecraft.potion.PotionEffect> active = mc.thePlayer.activePotionsMap.values();
        if (active == null || active.isEmpty()) return null;
        return active.stream()
                .sorted(Comparator.comparingInt(net.minecraft.potion.PotionEffect::getAmplifier).reversed())
                .collect(Collectors.toList());
    }

    private List<Row> buildRows() {
        List<Row> rows = new ArrayList<Row>();
        List<net.minecraft.potion.PotionEffect> list = activeSorted();
        if (list != null) {
            for (net.minecraft.potion.PotionEffect effect : list) {
                Potion potion = Potion.potionTypes[effect.getPotionID()];
                if (potion == null) continue;
                int amp = effect.getAmplifier() + 1;
                rows.add(new Row(I18n.format(potion.getName()),
                        amp > 1 ? toRoman(amp) : null,
                        formatDuration(effect.getDuration()),
                        getPotionColor(potion)));
            }
        }
        // Edit HUD 示例模式：没有真实效果时给三行假数据，方便选中 / 拖动 / 缩放
        if (rows.isEmpty() && example) {
            rows.add(new Row(I18n.format(Potion.moveSpeed.getName()), "II", "01:24",
                    getPotionColor(Potion.moveSpeed)));
            rows.add(new Row(I18n.format(Potion.damageBoost.getName()), null, "00:47",
                    getPotionColor(Potion.damageBoost)));
            rows.add(new Row(I18n.format(Potion.regeneration.getName()), null, "00:12",
                    getPotionColor(Potion.regeneration)));
        }
        return rows;
    }

    // ============================================================
    //  measure（与 render 必须同一套排版，命中框才会贴合画面）
    // ============================================================

    private static float contentWidth(Row r) {
        float w = DOT_R * 2f + GAP_DOT
                + RenderUtil.getStringWidth(r.name, FONT_SIZE, FONT);
        if (r.badge != null) {
            w += BADGE_GAP
                    + RenderUtil.getStringWidth(r.badge, BADGE_SIZE, BADGE_FONT)
                    + BADGE_PAD_X * 2f;
        }
        w += GAP_TEXT + RenderUtil.getStringWidth(r.duration, FONT_SIZE, FONT);
        return w;
    }

    @Override
    public void measure() {
        List<Row> rows = buildRows();
        if (rows.isEmpty()) {
            this.width = 72f;
            this.height = PAD_Y * 2f + ROW_H;
            return;
        }
        float max = 0f;
        for (Row r : rows) {
            float w = contentWidth(r);
            if (w > max) max = w;
        }
        this.width = PAD_X * 2f + max;
        this.height = PAD_Y * 2f + rows.size() * ROW_H;
    }

    @Override
    protected float getDefaultX() {
        return RenderUtil.getScaledWidth() - width * getScale() - 4f;
    }

    @Override
    protected float getDefaultY() {
        return RenderUtil.getScaledHeight() - height * getScale() - 4f;
    }

    // ============================================================
    //  render
    // ============================================================

    @Override
    public void render(float x, float y) {
        List<Row> rows = buildRows();
        if (rows.isEmpty()) return;
        float w = width;
        float h = height;
        if (w <= 0f || h <= 0f) return;

        // 1) blur（GL 队列在 NVG 帧前执行，圆角与面板一致）
        if (BlurRenderer.isAvailable()) {
            final float bx = x, by = y, bw = w, bh = h, br = RADIUS;
            NanoVGQueue.gl(() -> BlurRenderer.render(bx, by, bw, bh, br));
        }

        // 2) 面板底：主题底色（Dark 10% 黑 / Light 10% 白）+ 柔和阴影 + dropshadow 描边
        RenderUtil.drawDropShadow(x, y, w, h, 5f, 1.5f, RADIUS, PANEL_SHADOW);
        RenderUtil.drawRoundedRect(x, y, w, h, RADIUS, HUD.panelBg());
        RenderUtil.drawDropShadow(x, y, w, h, 2.5f, 1f, RADIUS, 0x33FFFFFF);

        float textX = x + PAD_X + DOT_R * 2f + GAP_DOT;
        float rightX = x + w - PAD_X;

        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            float rowTop = y + PAD_Y + i * ROW_H;
            float cy = rowTop + ROW_H / 2f;
            float dotCx = x + PAD_X + DOT_R;

            // 2) 药水色圆点：柔光 + 实心
            RenderUtil.drawCircleSmooth(dotCx, cy, DOT_R + DOT_GLOW,
                    RenderUtil.withAlpha(r.color, 0.20f));
            RenderUtil.drawCircleSmooth(dotCx, cy, DOT_R, r.color);

            // 3) 名称
            float cursor = textX;
            RenderUtil.drawStringVCentered(r.name, cursor, cy, NAME_COLOR, FONT_SIZE, FONT);
            cursor += RenderUtil.getStringWidth(r.name, FONT_SIZE, FONT);

            // 4) 等级徽章（II / III …）
            if (r.badge != null) {
                cursor += BADGE_GAP;
                float bw = RenderUtil.getStringWidth(r.badge, BADGE_SIZE, BADGE_FONT)
                        + BADGE_PAD_X * 2f;
                RenderUtil.drawRoundedRect(cursor, cy - BADGE_H / 2f, bw, BADGE_H,
                        BADGE_H / 2f, RenderUtil.withAlpha(r.color, 0.16f));
                RenderUtil.drawStringVCentered(r.badge, cursor + BADGE_PAD_X, cy,
                        r.color, BADGE_SIZE, BADGE_FONT);
                cursor += bw;
            }

            // 5) 倒计时（药水色，右对齐）
            float durW = RenderUtil.getStringWidth(r.duration, FONT_SIZE, FONT);
            RenderUtil.drawStringVCentered(r.duration, rightX - durW, cy,
                    RenderUtil.withAlpha(r.color, 0.90f), FONT_SIZE, FONT);

//            // 6) 行分隔线
//            if (i < rows.size() - 1) {
//                RenderUtil.drawRect(textX, rowTop + ROW_H - 0.5f,
//                        rightX - textX, 1f, SEP_COLOR);
//            }
        }
    }

    // ============================================================
    //  工具
    // ============================================================

    private static int getPotionColor(Potion potion) {
        Integer override = COLOR_OVERRIDES.get(potion.getId());
        if (override != null) return override;
        int rgb = potion.getLiquidColor() & 0xFFFFFF;
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        if (r + g + b < 180) {
            r = Math.min(255, r + 80);
            g = Math.min(255, g + 80);
            b = Math.min(255, b + 80);
        }
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static String toRoman(int n) {
        switch (n) {
            case 1: return "I";
            case 2: return "II";
            case 3: return "III";
            case 4: return "IV";
            case 5: return "V";
            default: return String.valueOf(n);
        }
    }

    private static String formatDuration(int ticks) {
        int sec = ticks / 20;
        int m = sec / 60;
        int s = sec % 60;
        return String.format("%02d:%02d", m, s);
    }
}
