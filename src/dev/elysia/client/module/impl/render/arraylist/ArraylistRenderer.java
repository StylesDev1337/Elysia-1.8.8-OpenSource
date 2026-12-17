package dev.elysia.client.module.impl.render.arraylist;

import cc.polyfrost.oneconfig.internal.assets.SVGs;
import cc.polyfrost.oneconfig.renderer.asset.SVG;
import dev.elysia.client.event.events.Render2DEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.ModuleManager;
import dev.elysia.client.module.impl.render.HUD;
import cc.polyfrost.oneconfig.renderer.font.Font;
import cc.polyfrost.oneconfig.renderer.font.Fonts;
import dev.elysia.client.nvg.render.RenderUtil;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/**
 * Samsara 风格的模块列表（Arraylist）渲染器。
 *
 * <p>特点：
 * <ul>
 *   <li>半透明圆角卡片背景（左侧圆角、右侧贴屏边）</li>
 *   <li>每行一根彩色竖条，带柔光层</li>
 *   <li>按行错开的流动彩虹（可关闭，改用自定义色相）</li>
 *   <li>弹簧滑入 / 收起动画，模块开关和排序变化都会平滑过渡</li>
 * </ul>
 *
 * <p>所有状态都是静态且逐帧同步，不依赖构造器时机（避免 OneConfig 在 Config
 * 构造期读取配置导致的 NPE）。
 */
public final class ArraylistRenderer {

    private static final float SLIDE_SPEED = 14f;
    private static final float GAP_SPEED = 9f;

    /**
     * 距屏幕右 / 上的留白
     */
    private static final float MARGIN_RIGHT = 6f;
    private static final float MARGIN_TOP = 6f;

    /**
     * 卡片内边距
     */
    private static final float PAD_X = 8f;
    private static final float CARD_EXTRA = 4f;

    private static final List<Entry> entries = new ArrayList<>();
    private static final List<Entry> visible = new ArrayList<>();

    private static final float SEG_GAP = 2f;

    private ArraylistRenderer() {
    }

    // ============================================================
    //  入口
    // ============================================================

    public static void render(Render2DEvent e) {
        HUD cfg = HUD.INSTANCE;
        if (cfg == null || e == null || e.getSr() == null) return;

        long now = System.nanoTime() / 1_000_000L;
        float fontSize = cfg.arraySize.getValue();
        Font font = pickFont(cfg);
        int barMode = barMode(cfg);

        syncEntries();
        for (Entry entry : entries) {
            entry.updateText(fontSize, font, cfg.arrayLowercase.isEnabled());
            entry.motion.visibility(entry.module.isEnabled(), now);
        }
        // 宽的在上面；宽度相同时按名字排，保证顺序稳定
        entries.sort(Comparator.comparingDouble((Entry en) -> -en.width)
                .thenComparing(en -> en.text));

        // 用固定比例的行高，切换字体时不会因字体度量差异而跳动
        float rowH = Math.max(10f, fontSize * 1.35f + 2f);
        float occupied = 0f;
        visible.clear();
        for (Entry entry : entries) {
            entry.motion.position(occupied, now);
            if (entry.motion.visible()) {
                visible.add(entry);
                occupied += entry.motion.contribution() * rowH;
            }
        }

        float right = e.getSr().getScaledWidth() - MARGIN_RIGHT;
        for (int i = 0; i < visible.size(); i++) {
            Entry entry = visible.get(i);
            float progress = entry.motion.progress();
            if (progress <= 0.002f) continue;
            int color = colorAt(i, cfg);
            float rowY = MARGIN_TOP + entry.motion.y();
            entry.render(right, rowY, rowH, progress, color, font, fontSize, barMode, cfg);
        }
    }

    // ============================================================
    //  状态同步
    // ============================================================

    private static void syncEntries() {
        Collection<Module> all = ModuleManager.INSTANCE.all();
        for (Module m : all) {
            boolean found = false;
            for (Entry entry : entries) {
                if (entry.module == m) {
                    found = true;
                    break;
                }
            }
            if (!found) entries.add(new Entry(m));
        }
        entries.removeIf(entry -> !all.contains(entry.module));
    }

    /**
     * 字体：McFont 优先（兼容旧开关），否则用下拉选择的等宽/比例字体。
     */
    private static Font pickFont(HUD cfg) {
        if (cfg.mcFont.getValue()) return Fonts.MINECRAFT_REGULAR;
        String selected = cfg.arrayFont.getSelected();
        if ("Mono Alt".equals(selected)) return Fonts.MONO_ALT;
        if ("Calibri".equals(selected)) return Fonts.STTF;
        return Fonts.MONO;
    }

    /**
     * 0 = 左竖条，1 = 右竖条，2 = 无
     */
    private static int barMode(HUD cfg) {
        String selected = cfg.arrayBar.getSelected();
        if ("Left".equals(selected)) return 0;
        if ("None".equals(selected)) return 2;
        return 1;
    }

    private static int colorAt(int index, HUD cfg) {
        if (cfg.arrayRainbow.isEnabled()) {
            // 每行错开 500ms ≈ 25° 色相，形成从上到下的彩虹梯度
            return RenderUtil.rainbow(index * 500, 0.72f, 1f);
        }
        float hue = cfg.arrayHue.getValue() / 360f;
        return Color.HSBtoRGB(hue, 0.68f, 1f) | 0xFF000000;
    }

    /**
     * 按模块分类取分类 SVG；MOVEMENT 没有专用图标，用 MISC 代替。
     */
    private static SVG svgFor(Category category) {
        if (category == null) return null;
        switch (category) {
            case COMBAT:
                return SVGs.COMBAT;
            case MOVEMENT:
                return SVGs.MISC;
            case PLAYER:
                return SVGs.PLAYER;
            case RENDER:
                return SVGs.RENDER;
            case MISC:
                return SVGs.MISC;
            default:
                return SVGs.MISC;
        }
    }

    // ============================================================
    //  单行
    // ============================================================

    private static final class Entry {
        final Module module;
        final Motion motion = new Motion();
        String text = "";
        float width;

        Entry(Module module) {
            this.module = module;
        }

        void updateText(float fontSize, Font font, boolean lower) {
            String name = lower ? module.getName().toLowerCase() : module.getName();
            // 名字没变时没必要重算宽度
            if (!name.equals(text)) {
                text = name;
                width = RenderUtil.getStringWidth(text, fontSize, font);
            } else if (width <= 0f) {
                width = RenderUtil.getStringWidth(text, fontSize, font);
            }
        }

        void render(float right, float rowY, float rowH, float progress,
                    int color, Font font, float fontSize, int barMode, HUD cfg) {
            // 整行宽 = 图标底 + 间隙 + 文字宽 + 左右 padding
            float iconBox = rowH - 2f;
            float totalW = iconBox + SEG_GAP + width + PAD_X * 2f;
            float slide = (totalW + 4f) * (1f - progress);
            float alpha = Math.max(0f, Math.min(1f, progress));

            // 文字底右边贴屏边（CARD_EXTRA 让右圆角不露白边），左边随 slide 滑入
            float textBoxRight = right + CARD_EXTRA;
            float textBoxLeft = textBoxRight - (width + PAD_X * 2f) + slide;
            float textBoxY = rowY - 0.5f;
            float textBoxH = rowH + 1f;

            // 图标底：在文字底左侧，跟着 slide
            float iconBoxX = textBoxLeft - SEG_GAP - iconBox;
            float iconBoxY = rowY + 1f;

            // 1) 图标底（单独背景，圆角，左侧圆右侧直角贴文字底）
            if (cfg.arrayBackground.isEnabled()) {
                RenderUtil.drawRoundedRectVaried(
                        iconBoxX, iconBoxY, iconBox, iconBox,
                        RenderUtil.withAlpha(0x990B0B10, alpha),
                        3f, 0f, 0f, 3f);
            }

            // 2) 图标底里的分类 SVG
            SVG icon = svgFor(module.getCategory());
            if (icon != null) {
                float svgSize = iconBox * 0.62f;
                RenderUtil.drawSvg(icon,
                        iconBoxX + (iconBox - svgSize) / 2f,
                        iconBoxY + (iconBox - svgSize) / 2f,
                        svgSize, svgSize,
                        RenderUtil.withAlpha(color, alpha));
            }

            // 3) 文字底（单独背景，左侧直角贴图标底，右侧圆角贴屏边）
            if (cfg.arrayBackground.isEnabled()) {
                RenderUtil.drawRoundedRectVaried(
                        textBoxLeft, textBoxY, textBoxRight - textBoxLeft, textBoxH,
                        RenderUtil.withAlpha(0x990B0B10, alpha),
                        0f, 3f, 3f, 0f);
            }

            // 4) 彩色竖条
            if (barMode != 2) {
                float bx = barMode == 0 ? iconBoxX + 1.5f : textBoxRight - 1f;
                float barH = Math.max(4f, rowH - 6f);
                float barY = rowY + (rowH - barH) / 2f;
                RenderUtil.drawRoundedRect(
                        bx - 0.75f, barY - 0.5f, 3f, barH + 1f, 1.5f,
                        RenderUtil.withAlpha(color, 0.28f * alpha));
                RenderUtil.drawRoundedRect(
                        bx, barY, 1.5f, barH, 0.75f,
                        RenderUtil.withAlpha(color, alpha));
            }

            // 5) 文字（在文字底里，左侧 padding 后开始）
            float textX = textBoxLeft + PAD_X;
            float textH = RenderUtil.getStringHeight(fontSize);
            float textY = rowY + (rowH - textH) / 2f;
            RenderUtil.drawString(text, textX, textY,
                    RenderUtil.withAlpha(color, alpha), fontSize, font, false);
        }
        // ============================================================
        //  动画
        // ============================================================

        private static final class Spring {
            private final double rate;
            private double value;
            private double velocity;
            private double target;
            private long last = -1L;

            Spring(double rate) {
                this.rate = rate;
                this.value = this.target = 0d;
            }

            void to(double target, long now) {
                if (last >= 0L && now > last) {
                    double dt = (now - last) / 1000.0;
                    double offset = value - this.target;
                    double linear = velocity + rate * offset;
                    double decay = Math.exp(-rate * dt);
                    value = this.target + (offset + linear * dt) * decay;
                    velocity = (velocity - rate * linear * dt) * decay;
                }
                last = now;
                this.target = target;
            }

            double value() {
                return value;
            }
        }

        private static final class Motion {
            private final Spring horizontal = new Spring(SLIDE_SPEED);
            private final Spring occupied = new Spring(GAP_SPEED);
            private boolean enabled;
            private float y;
            private long changedAt = Long.MIN_VALUE / 2;

            void visibility(boolean on, long now) {
                if (enabled != on) {
                    enabled = on;
                    changedAt = now;
                }
                horizontal.to(on ? 1d : 0d, now);
                // 关闭后短暂保留高度，让收起动画有位置可走
                occupied.to(on || (now - changedAt) < 100L ? 1d : 0d, now);
            }

            void position(float y, long now) {
                this.y = y;
            }

            float progress() {
                return (float) clamp(horizontal.value(), 0d, 1d);
            }

            float contribution() {
                return (float) clamp(occupied.value(), 0d, 1d);
            }

            float y() {
                return y;
            }

            boolean visible() {
                return enabled || progress() > 0.001f || contribution() > 0.001f;
            }

            private static double clamp(double v, double lo, double hi) {
                return Math.max(lo, Math.min(hi, v));
            }
        }
    }

}
