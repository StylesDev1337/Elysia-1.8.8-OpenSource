package dev.elysia.client.hud.impl;

import dev.elysia.client.hud.Position;
import dev.elysia.client.util.client.Resolution;
import dev.elysia.client.nvg.font.Font;
import dev.elysia.client.nvg.font.Fonts;
import dev.elysia.client.hud.ModuleHud;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.ModuleManager;
import dev.elysia.client.module.impl.render.Arraylist;
import dev.elysia.client.module.impl.render.HUD;
import dev.elysia.client.nvg.NanoVGQueue;
import dev.elysia.client.nvg.render.BlurRenderer;
import dev.elysia.client.nvg.render.RenderUtil;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Arraylist HUD —— 右上角的已启用模块列表（极简版）。
 *
 * <p>彩色模块名右对齐；每行按自身文字长度画一条半透明背景（右侧齐平、左侧圆角），
 * 随入场动画从右侧展开 + 淡入。行间距压到最小（ROW_GAP = 0）。
 */
public class ArraylistHud extends ModuleHud {

    // ---- 布局 ----
    private static final float SLIDE_SPEED = 14f;
    private static final float ROW_GAP = 0f;        // 行间无间隙
    private static final float PAD_X = 2f;          // 左右留白（很小）
    private static final float MIN_ROW_H = 10f;
    private static final float MIN_WIDTH = 40f;
    private static final float MIN_HEIGHT = 12f;

    private static final Comparator<Entry> ORDER = Comparator
            .comparingDouble((Entry e) -> -e.width)
            .thenComparing(e -> e.text);

    private final Arraylist module;
    private final List<Entry> entries = new ArrayList<>();
    private final Map<Module, Entry> entryMap = new HashMap<>();
    private boolean orderDirty = true;
    private final List<Entry> drawList = new ArrayList<>();

    private float rowH = 12f;
    private long lastFailureLog;

    public ArraylistHud(Arraylist module) {
        super(module, Position.AnchorPosition.TOP_RIGHT.ordinal());
        this.module = module;
    }

    // ============================================================
    //  ModuleHud
    // ============================================================

    @Override
    public void measure() {
        if (module == null) {
            width = MIN_WIDTH;
            height = MIN_HEIGHT;
            return;
        }
        try {
            syncEntries();
            refreshText();

            float maxW = 0f;
            float totalH = 0f;
            int shown = 0;
            for (Entry entry : entries) {
                if (!entry.shown()) continue;
                shown++;
                maxW = Math.max(maxW, entry.width);
                totalH += entry.motion.contribution() * (rowH + ROW_GAP);
            }
            if (shown == 0) {
                width = MIN_WIDTH;
                height = MIN_HEIGHT;
                return;
            }
            width = Math.max(maxW + PAD_X * 2f, MIN_WIDTH);
            height = Math.max(totalH - ROW_GAP, rowH);
        } catch (Throwable t) {
            width = MIN_WIDTH;
            height = MIN_HEIGHT;
        }
    }

    @Override
    protected void update() {
        if (module == null) return;
        try {
            updateImpl();
        } catch (Throwable t) {
            logFailure("update", t);
        }
    }

    @Override
    public void render(float x, float y) {
        if (module == null) return;
        try {
            renderImpl(x, y);
        } catch (Throwable t) {
            logFailure("render", t);
        }
    }

    private void logFailure(String phase, Throwable t) {
        long now = System.currentTimeMillis();
        if (now - lastFailureLog < 1000L) return;
        lastFailureLog = now;
        System.err.println("[Elysia] Arraylist." + phase + " failed:");
        t.printStackTrace();
    }

    private void updateImpl() {
        long now = System.nanoTime() / 1_000_000L;

        float fontSize = module.arraySize.getValue();
        Font font = pickFont();
        boolean lower = module.arrayLowercase.isEnabled();

        int prevCount = entries.size();
        syncEntries();
        if (entries.size() != prevCount) orderDirty = true;
        for (Entry entry : entries) {
            if (entry.updateText(fontSize, font, lower)) orderDirty = true;
            entry.motion.visibility(shouldShow(entry.module), now);
        }
        if (orderDirty) {
            entries.sort(ORDER);
            orderDirty = false;
        }

        rowH = rowHeight(fontSize, font);

        float occupied = 0f;
        for (Entry entry : entries) {
            entry.motion.position(occupied, now);
            if (entry.shown()) {
                occupied += entry.motion.contribution() * (rowH + ROW_GAP);
            }
        }
    }

    private boolean shouldShow(Module m) {
        if (!m.isEnabled()) return false;
        if (module.arrayNoRender.isEnabled() && m.getCategory() == Category.RENDER) return false;
        return true;
    }

    private void renderImpl(float x, float y) {
        if (entries.isEmpty()) return;

        final float fontSize = module.arraySize.getValue();
        final Font font = pickFont();
        final float textH = RenderUtil.getTextHeight(fontSize, font);

        // 收集可见行
        drawList.clear();
        for (Entry entry : entries) {
            if (!entry.shown()) continue;
            if (entry.motion.progress() <= 0.003f) continue;
            drawList.add(entry);
        }
        if (drawList.isEmpty()) return;

        final float BG_PAD_X = 3f;   // 背景在文字左侧多留一点
        final float RADIUS = 3.5f;
        final int BG_COLOR = 0x59000000;

        // HUD 右边界（右对齐）
        float right = x + width;
        float rightText = right - PAD_X;

        // 先画所有行的背景条：每行按该模块自己的名字长度，右边缘贴齐 HUD 右边
        for (Entry entry : drawList) {
            float progress = entry.motion.progress();
            float lineLeft = rightText - entry.width
                    + (entry.width + PAD_X) * (1f - progress);
            float rowY = y + entry.motion.y();
            float bgLeft = lineLeft - BG_PAD_X;
            float bgW = right - bgLeft;
            if (bgW > 1f) {
                RenderUtil.drawRoundedRectVaried(
                        bgLeft, rowY, bgW, rowH, BG_COLOR,
                        RADIUS, 0f, 0f, RADIUS
                );
            }
        }

        // 再画文字，保证入场动画期间行重叠时文字始终在最上层
        for (int i = 0; i < drawList.size(); i++) {
            Entry entry = drawList.get(i);
            int color = colorAt(i);
            float progress = entry.motion.progress();
            float alpha = clamp01(progress);

            // 每一行右对齐到 rightText，入场时从右侧滑入
            float lineLeft = rightText - entry.width
                    + (entry.width + PAD_X) * (1f - progress);

            float rowY = y + entry.motion.y();
            float textY = rowY + (rowH - textH) / 2f;
            RenderUtil.drawString(entry.text, lineLeft, textY,
                    RenderUtil.withAlpha(color, alpha), fontSize, font, false);

            if (!entry.suffix.isEmpty()) {
                float suffixX = lineLeft + entry.nameWidth
                        + (entry.suffixGapWidth - entry.suffixWidth);
                RenderUtil.drawString(entry.suffix, suffixX, textY,
                        RenderUtil.withAlpha(0xFFAAAAAA, alpha), fontSize, font, false);
            }
        }
    }

    @Override
    protected float getDefaultX() {
        return Resolution.getScaledWidth() - width * getScale() - 6f;
    }

    @Override
    protected float getDefaultY() {
        return 6f;
    }

    // ============================================================
    //  逻辑
    // ============================================================

    private void syncEntries() {
        Collection<Module> all = ModuleManager.INSTANCE.all();
        for (Module m : all) {
            if (!entryMap.containsKey(m)) {
                Entry en = new Entry(m);
                entryMap.put(m, en);
                entries.add(en);
            }
        }
        entries.removeIf(en -> !all.contains(en.module));
        entryMap.keySet().removeIf(m -> !all.contains(m));
    }

    private void refreshText() {
        float fontSize = module.arraySize.getValue();
        Font font = pickFont();
        boolean lower = module.arrayLowercase.isEnabled();
        for (Entry entry : entries) entry.updateText(fontSize, font, lower);
    }

    private Font pickFont() {
        String selected;
        try {
            selected = module.arrayFont.getSelected();
        } catch (Throwable t) {
            // 旧配置索引越界（字体列表已精简）时兜底到默认字体
            selected = null;
        }
        if ("Mono".equals(selected)) return Fonts.MONO;
        if ("Space Grotesk Bold".equals(selected)) return Fonts.SPACE_GROTESK_BOLD;
        return Fonts.SPACE_GROTESK_MEDIUM;
    }

    private static float rowHeight(float fontSize, Font font) {
        float textH;
        try {
            textH = RenderUtil.getTextHeight(fontSize, font);
        } catch (Throwable t) {
            textH = fontSize * 1.3f;
        }
        return Math.max(MIN_ROW_H, textH + 1f); // 只留 1px 余量
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private int colorAt(int index) {
        return HUD.accentColor();
    }

    private static float wave(long now, int index) {
        return (float) (0.5 + 0.5 * Math.sin((now / 500.0) + index * 0.3));
    }

    // ============================================================
    //  Entry + Spring + Motion
    // ============================================================
    private static final class Entry {
        final Module module;
        final Motion motion = new Motion();

        String text = "";          // 模块名（按 lowercase 处理）
        String suffix = "";        // ★ 灰色后缀
        float nameWidth;           // 名字段宽度
        float suffixWidth;         // 后缀段宽度
        float suffixGapWidth;      // " " + suffix 的总宽
        float width;               // 总宽 = nameWidth + suffixGapWidth
        float fontSize;
        Font font;
        boolean lower;

        Entry(Module module) {
            this.module = module;
        }

        boolean shown() {
            return module.isEnabled() || motion.visible();
        }

        boolean updateText(float fontSize, Font font, boolean lower) {
            String rawName = module.getName();
            String name = lower ? rawName.toLowerCase() : rawName;
            String rawSuffix = module.getSuffix();                 // ★ 取后缀
            String suf = rawSuffix == null ? "" : rawSuffix.trim();

            if (name.equals(text) && suf.equals(suffix)
                    && fontSize == this.fontSize && font == this.font
                    && lower == this.lower && width > 0f) {
                return false;
            }
            float oldWidth = this.width;
            this.text = name;
            this.suffix = suf;
            this.fontSize = fontSize;
            this.font = font;
            this.lower = lower;

            this.nameWidth = RenderUtil.getStringWidth(name, fontSize, font);
            this.suffixWidth = suf.isEmpty() ? 0f
                    : RenderUtil.getStringWidth(suf, fontSize, font);
            this.suffixGapWidth = suf.isEmpty() ? 0f
                    : RenderUtil.getStringWidth(" " + suf, fontSize, font);
            this.width = this.nameWidth + this.suffixGapWidth;
            return this.width != oldWidth;
        }
    }

    private static final class Spring {
        private final double rate;
        private double value, velocity, target;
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
        private final Spring occupied = new Spring(9f);
        private boolean enabled;
        private float y;
        private long changedAt = Long.MIN_VALUE / 2;

        void visibility(boolean on, long now) {
            if (enabled != on) {
                enabled = on;
                changedAt = now;
            }
            horizontal.to(on ? 1d : 0d, now);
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