package dev.elysia.client.gui.hud.impl;

import dev.elysia.client.gui.hud.Position;
import dev.elysia.client.util.client.Resolution;
import dev.elysia.client.nvg.font.Font;
import dev.elysia.client.nvg.font.Fonts;
import dev.elysia.client.gui.hud.ModuleHud;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.ModuleManager;
import dev.elysia.client.module.impl.render.Arraylist;
import dev.elysia.client.module.impl.render.HUD;
import dev.elysia.client.nvg.NanoVGQueue;
import dev.elysia.client.nvg.render.BlurRenderer;
import dev.elysia.client.nvg.render.RenderUtil;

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

    // 复用每帧的渲染缓冲，避免逐帧分配 ArrayList / float[]
    private final List<Entry> drawList = new ArrayList<>();
    private float[] rowBgLeft = new float[0];
    private float[] rowBgW = new float[0];
    private float[] rowYArr = new float[0];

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

        drawList.clear();
        for (Entry entry : entries) {
            if (!entry.shown()) continue;
            if (entry.motion.progress() <= 0.003f) continue;
            drawList.add(entry);
        }
        if (drawList.isEmpty()) return;

        final float BG_PAD_X = 3f;
        final float RADIUS = 3.5f;
        final int BG_COLOR = HUD.panelBg();   // Dark 10% 黑 / Light 10% 白
        final int OUTLINE_COLOR = 0x33FFFFFF;
        final float OUTLINE_W = 1f;
        final float BLUR_RADIUS = 10f;   // ★ blur 更大

        float right = x + width;
        float rightText = right - PAD_X;
        int size = drawList.size();

        // ===== 1) 先算每行几何（复用数组，容量不足才扩容）
        if (rowBgLeft.length < size) {
            rowBgLeft = new float[size];
            rowBgW = new float[size];
            rowYArr = new float[size];
        }
        float minLeft = right;
        float minTop  = Float.MAX_VALUE;
        float maxBottom = -Float.MAX_VALUE;

        for (int i = 0; i < size; i++) {
            Entry entry = drawList.get(i);
            float progress = entry.motion.progress();
            float lineLeft = rightText - entry.width
                    + (entry.width + PAD_X) * (1f - progress);
            float rowY = y + entry.motion.y();
            float bgLeft = lineLeft - BG_PAD_X;
            float bgW = right - bgLeft;
            rowBgLeft[i] = bgLeft;
            rowBgW[i] = bgW;
            rowYArr[i] = rowY;
            minLeft = Math.min(minLeft, bgLeft);
            minTop = Math.min(minTop, rowY);
            maxBottom = Math.max(maxBottom, rowY + rowH);
        }

        // ===== 2) 逐行背景 + 左侧阶梯圆角 + 右侧首尾圆角 =====
        for (int i = 0; i < size; i++) {
            float bgLeft = rowBgLeft[i];
            float bgW = rowBgW[i];
            float rowY = rowYArr[i];
            if (bgW <= 1f) continue;

            // 左侧：按台阶突出量动态圆角（不缩回去）
            float diffPrev = (i > 0) ? Math.max(0f, rowBgW[i] - rowBgW[i - 1]) : RADIUS;
            float diffNext = (i < size - 1) ? Math.max(0f, rowBgW[i] - rowBgW[i + 1]) : RADIUS;

            int curW  = Math.round(bgW);
            int prevW = (i > 0) ? Math.round(rowBgW[i - 1]) : curW;
            int nextW = (i < size - 1) ? Math.round(rowBgW[i + 1]) : curW;

            boolean isTopOfSegment    = (i == 0) || curW > prevW;
            boolean isBottomOfSegment = (i == size - 1) || curW > nextW;

            float rTL = isTopOfSegment    ? Math.min(RADIUS, diffPrev) : 0f;
            float rBL = isBottomOfSegment ? Math.min(RADIUS, diffNext) : 0f;

            // ★ 右侧：最顶行右上圆、最底行右下圆，中间直角
            float rTR = (i == 0) ? RADIUS : 0f;
            float rBR = (i == size - 1) ? RADIUS : 0f;

            // 毛玻璃：逐行按本行实际底色矩形做现场模糊（直角区域与阶梯背景完全重合）
            if (BlurRenderer.isAvailable()) {
                final float blurX = bgLeft, blurY = rowY, blurW = bgW, blurH = rowH;
                NanoVGQueue.gl(() -> BlurRenderer.render(blurX, blurY, blurW, blurH, 0f));
            }

            RenderUtil.drawRoundedRectVaried(
                    bgLeft, rowY, bgW, rowH, BG_COLOR,
                    rTL, rTR, rBR, rBL
            );
        }

        // ===== 4) 文字层 =====
        for (int i = 0; i < size; i++) {
            Entry entry = drawList.get(i);
            int color = colorAt(i);
            float progress = entry.motion.progress();
            float alpha = clamp01(progress);

            float lineLeft = rightText - entry.width
                    + (entry.width + PAD_X) * (1f - progress);
            float rowY = rowYArr[i];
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
        for (Entry entry : entries) {
            if (entry.updateText(fontSize, font, lower)) orderDirty = true;
        }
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
        // 直接用 HUD 的「按位置取主题色」，它会跟随 colorMode / themeColor / secondColor
        // 每行相位错开，形成流动
        int n = Math.max(1, entries.size());
        float t = (float) (index / (double) n);   // 0..1
        return HUD.accentColorAt(t);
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

        /** @return 文本/宽度是否变化（用于决定是否需要重排） */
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