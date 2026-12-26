package dev.elysia.client.gui.clickgui;

import dev.elysia.client.nvg.font.Fonts;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.ModuleManager;
import dev.elysia.client.module.impl.render.HUD;
import dev.elysia.client.nvg.render.BlurRenderer;
import dev.elysia.client.nvg.render.RenderUtil;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Elysia 自研 ClickGui —— 基于 Index/Aluminium 骨架，视觉统一为
 * 「10% 黑 + blur + drop shadow + 动态主题色」极简风格。
 *
 * <p>顶部为搜索栏，中部为分类横排面板，最右侧为 Configs 预设管理面板。
 * 右 Shift 开关；打开时配置改动实时落盘，关闭时统一保存。
 */
public class ClickGui extends GuiScreen {

    private static final float PANEL_GAP = 10f;
    private static final float PANEL_Y = 42f;
    private static final float SEARCH_W = 260f;
    private static final float SEARCH_H = 24f;
    private static final float SEARCH_Y = 10f;
    private static final long ANIM_MS = 200L;
    // 字段
    private float editHudHover = 0f;
    private static final float EDIT_BTN_W = 96f;
    private static final float EDIT_BTN_H = 22f;
    private static final float EDIT_BTN_MARGIN = 12f;

    private static ClickGui instance;

    private final List<CategoryPanel> panels = new ArrayList<CategoryPanel>();
    private ConfigsPanel configsPanel;

    private long openTime = 0L;
    /** 每次打开界面都要重放开场动画：initGui 在面板已建好时会提前 return，
     *  所以 openTime 的重置必须放在该 return 之前，否则只有第一次打开有动画。 */
    private boolean needOpenAnim = true;
    private int lastWidth = -1;
    private int lastHeight = -1;

    private String search = "";
    private boolean searchFocused = false;

    private ClickGui() {}

    public static ClickGui get() {
        if (instance == null) instance = new ClickGui();
        return instance;
    }

    @Override
    public void initGui() {
        // 开场动画时间戳：必须在下面的提前 return 之前重置，
        // 否则第二次打开时 openTime 还是旧值 → progress() 恒为 1 → 动画只播一次。
        if (needOpenAnim) {
            openTime = System.currentTimeMillis();
            needOpenAnim = false;
        }
        if (!panels.isEmpty() && lastWidth == this.width && lastHeight == this.height) return;
        panels.clear();
        lastWidth = this.width;
        lastHeight = this.height;

        Category[] categories = Category.values();
        float total = categories.length * CategoryPanel.PANEL_WIDTH
                + categories.length * PANEL_GAP
                + ConfigsPanel.PANEL_WIDTH;
        float startX = 30f;
        if (startX + total > this.width - 8f) {
            startX = Math.max(8f, (this.width - total) / 2f);
        }
        float cx = startX;
        for (int i = 0; i < categories.length; i++) {
            CategoryPanel panel = new CategoryPanel(categories[i], cx, PANEL_Y);
            panel.setFilter(search);
            panels.add(panel);
            cx += CategoryPanel.PANEL_WIDTH + PANEL_GAP;
        }
        configsPanel = new ConfigsPanel(cx, PANEL_Y);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        float ease = easeOutCubic(progress());

        // 背景 blur + 遮罩（不加缩放）
        if (BlurRenderer.isAvailable()) {
            BlurRenderer.render(0f, 0f, this.width, this.height, 0f);
        }
        RenderUtil.drawRect(0f, 0f, this.width, this.height, (int) (0x1A * ease) << 24);

        // ---- 面板区：从中心缩放展开 + 淡入 ----
        // 缩放：0.92 → 1（ease 已 easeOutCubic，带一点减速感）
        float scale = 0.92f + 0.08f * ease;
        // 淡入：0 → 1
        float alpha = Math.min(1f, ease * 1.15f);   // 略快于缩放，避免面板看不清时还在动

        long vg = dev.elysia.client.nvg.NanoVGQueue.vg();
        if (vg != 0L) {
            dev.elysia.client.nvg.NanoVGQueue.nvg(() -> {
                org.lwjgl.nanovg.NanoVG.nvgSave(vg);
                // 以屏幕中心为缩放中心
                org.lwjgl.nanovg.NanoVG.nvgTranslate(vg, this.width / 2f, this.height / 2f);
                org.lwjgl.nanovg.NanoVG.nvgScale(vg, scale, scale);
                org.lwjgl.nanovg.NanoVG.nvgTranslate(vg, -this.width / 2f, -this.height / 2f);
            });
        }

        drawSearch(mouseX, mouseY, ease);
        drawEditHudButton(mouseX, mouseY);

        for (CategoryPanel panel : panels) {
            panel.update(mouseX, mouseY);
            panel.render();
        }
        if (configsPanel != null) {
            configsPanel.update(mouseX, mouseY);
            configsPanel.render();
        }

        // ---- 恢复缩放 + 全局 alpha ----
        if (vg != 0L) {
            dev.elysia.client.nvg.NanoVGQueue.nvg(() -> {
                org.lwjgl.nanovg.NanoVG.nvgRestore(vg);
            });
        }
        RenderUtil.setGlobalAlpha(alpha);
    }

    private void drawSearch(int mouseX, int mouseY, float ease) {
        float sx = (this.width - SEARCH_W) / 2f;
        int accent = HUD.accentColor();
        boolean hover = mouseX >= sx && mouseX <= sx + SEARCH_W
                && mouseY >= SEARCH_Y && mouseY <= SEARCH_Y + SEARCH_H;
        if (BlurRenderer.isAvailable()) {
            BlurRenderer.render(sx, SEARCH_Y, SEARCH_W, SEARCH_H, 6f);
        }
        RenderUtil.drawDropShadow(sx, SEARCH_Y, SEARCH_W, SEARCH_H, 2f, 1.5f, 6f,
                (int) (0x40 * ease) << 24);
        RenderUtil.drawRoundedRect(sx, SEARCH_Y, SEARCH_W, SEARCH_H, 6f, HUD.panelBg());
        RenderUtil.drawRoundedOutline(sx, SEARCH_Y, SEARCH_W, SEARCH_H, 6f, 1f, 0,
                (searchFocused || hover) ? RenderUtil.withAlpha(accent, 0.65f) : 0x33FFFFFF);
        RenderUtil.drawRoundedRect(sx + 8f, SEARCH_Y + 7f, 2f, SEARCH_H - 14f, 1f, accent);

        String shown = search.isEmpty() ? "Search modules..." : search;
        RenderUtil.drawStringVCentered(shown, sx + 16f, SEARCH_Y + SEARCH_H / 2f,
                search.isEmpty() ? 0x80FFFFFF : 0xFFF2F2F2, 10f, Fonts.SPACE_GROTESK_MEDIUM);

        if (!search.isEmpty()) {
            String clear = "x";
            float cw = RenderUtil.getStringWidth(clear, 10f, Fonts.SPACE_GROTESK_MEDIUM);
            RenderUtil.drawStringVCentered(clear, sx + SEARCH_W - 12f - cw,
                    SEARCH_Y + SEARCH_H / 2f, 0x90FFFFFF, 10f, Fonts.SPACE_GROTESK_MEDIUM);
        }
    }

    private void drawEditHudButton(int mouseX, int mouseY) {
        // ★ 左下角：左边 margin，底边往上 margin
        float bx = EDIT_BTN_MARGIN;
        float by = this.height - EDIT_BTN_H - EDIT_BTN_MARGIN;

        boolean hover = mouseX >= bx && mouseX <= bx + EDIT_BTN_W
                && mouseY >= by && mouseY <= by + EDIT_BTN_H;

        editHudHover += ((hover ? 1f : 0f) - editHudHover) * 0.25f;
        float t = editHudHover;

        int accent = HUD.accentColor();

        if (BlurRenderer.isAvailable()) {
            BlurRenderer.render(bx, by, EDIT_BTN_W, EDIT_BTN_H, 6f);
        }
        RenderUtil.drawRoundedRect(bx, by, EDIT_BTN_W, EDIT_BTN_H, 6f,
                RenderUtil.interpolateColor(HUD.panelBg(), RenderUtil.withAlpha(accent, 0.28f), t));
        RenderUtil.drawRoundedOutline(bx, by, EDIT_BTN_W, EDIT_BTN_H, 6f, 1f, 0,
                RenderUtil.interpolateColor(0x33FFFFFF, RenderUtil.withAlpha(accent, 0.9f), t));

        String label = "Edit HUD";
        float tw = RenderUtil.getStringWidth(label, 10f, Fonts.SPACE_GROTESK_MEDIUM);
        RenderUtil.drawStringVCentered(label, bx + (EDIT_BTN_W - tw) / 2f,
                by + EDIT_BTN_H / 2f, 0xFFFFFFFF, 10f, Fonts.SPACE_GROTESK_MEDIUM);
    }

    private float progress() {
        if (openTime <= 0L) return 1f;
        long delta = System.currentTimeMillis() - openTime;
        if (delta <= 0L) return 0f;
        return Math.min(1f, delta / (float) ANIM_MS);
    }

    private static float easeOutCubic(float t) {
        float inv = 1f - t;
        return 1f - inv * inv * inv;
    }

    // ============================================================
    //  输入
    // ============================================================

    @Override
    public void handleMouseInput() throws IOException {
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0 && this.mc != null && this.mc.displayWidth > 0 && this.mc.displayHeight > 0) {
            int mouseX = Mouse.getEventX() * this.width / this.mc.displayWidth;
            int mouseY = this.height - Mouse.getEventY() * this.height / this.mc.displayHeight - 1;
            for (CategoryPanel panel : panels) panel.scroll(mouseX, mouseY, wheel);
            if (configsPanel != null) configsPanel.scroll(mouseX, mouseY, wheel);
        }
        super.handleMouseInput();
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        float bx = EDIT_BTN_MARGIN;
        float by = this.height - EDIT_BTN_H - EDIT_BTN_MARGIN;
        if (mouseButton == 0
                && mouseX >= bx && mouseX <= bx + EDIT_BTN_W
                && mouseY >= by && mouseY <= by + EDIT_BTN_H) {
            this.mc.displayGuiScreen(new dev.elysia.client.gui.GuiHudEditor());
            return;
        }


        float sx = (this.width - SEARCH_W) / 2f;
        if (mouseX >= sx && mouseX <= sx + SEARCH_W
                && mouseY >= SEARCH_Y && mouseY <= SEARCH_Y + SEARCH_H) {
            searchFocused = true;
            if (mouseButton == 0 && !search.isEmpty()
                    && mouseX >= sx + SEARCH_W - 24f) {
                setSearch("");
            }
            return;
        }
        searchFocused = false;
        for (CategoryPanel panel : panels) panel.mouseClicked(mouseX, mouseY, mouseButton);
        if (configsPanel != null) configsPanel.mouseClicked(mouseX, mouseY, mouseButton);
    }

    @Override
    protected void mouseClickMove(int mouseX, int mouseY, int clickedMouseButton, long timeSinceLastClick) {
        for (CategoryPanel panel : panels) panel.mouseClickMove(mouseX, mouseY, clickedMouseButton);
        if (configsPanel != null) configsPanel.mouseClickMove(mouseX, mouseY, clickedMouseButton);
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int state) {
        for (CategoryPanel panel : panels) panel.mouseReleased(mouseX, mouseY, state);
        if (configsPanel != null) configsPanel.mouseReleased(mouseX, mouseY, state);
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (keyCode == Keyboard.KEY_ESCAPE) {
            if (configsPanel != null && configsPanel.keyTyped(typedChar, keyCode)) return;
            for (CategoryPanel panel : panels) panel.cancelBindListen();
            this.mc.displayGuiScreen(null);
            return;
        }
        if (configsPanel != null && configsPanel.keyTyped(typedChar, keyCode)) return;
        if (searchFocused) {
            if (keyCode == Keyboard.KEY_BACK && !search.isEmpty()) {
                setSearch(search.substring(0, search.length() - 1));
                return;
            }
            if (typedChar >= 32 && typedChar != 127 && search.length() < 48) {
                setSearch(search + typedChar);
                return;
            }
            return;
        }
        for (CategoryPanel panel : panels) {
            if (panel.keyTyped(keyCode)) return;
        }
        super.keyTyped(typedChar, keyCode);
    }

    private void setSearch(String value) {
        this.search = value == null ? "" : value;
        for (CategoryPanel panel : panels) panel.setFilter(this.search);
    }

    @Override
    public void onGuiClosed() {
        needOpenAnim = true;
        ModuleManager.INSTANCE.save();
        if (configsPanel != null) configsPanel.refresh();
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
