package dev.elysia.client.gui;

import dev.elysia.client.config.option.HudOption;
import dev.elysia.client.gui.hud.Hud;
import dev.elysia.client.gui.hud.HudManager;
import dev.elysia.client.gui.hud.Position;
import dev.elysia.client.nvg.font.Fonts;
import dev.elysia.client.nvg.render.BlurRenderer;
import dev.elysia.client.nvg.render.RenderUtil;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.io.IOException;
import java.util.List;

/**
 * HUD 编辑界面。
 *
 * <ul>
 *   <li>左键拖动 —— 改位置；</li>
 *   <li>滚轮 或 拖动右下角手柄 —— 改缩放（顶部右侧实时显示缩放百分比）；</li>
 *   <li>单击 —— 选中 HUD（高亮边框）；</li>
 *   <li>R —— 重置选中 HUD；ESC —— 退出。</li>
 * </ul>
 */
public class GuiHudEditor extends GuiScreen {

    // ---- 缩放 ----
    private static final float MIN_SCALE = 0.2f;
    private static final float MAX_SCALE = 5f;
    private static final float WHEEL_STEP = 0.1f;

    // ---- 右下角缩放手柄 ----
    private static final float HANDLE_SIZE = 7f;
    private static final float HANDLE_GRAB = 10f;

    // ---- 配色 ----
    private static final int COLOR_SELECTED = 0xFFFFCC33;
    private static final int COLOR_ACTIVE = 0xFFFFE58A;
    private static final int COLOR_HOVER = 0x80FFFFFF;
    private static final int COLOR_TEXT = 0xE6FFFFFF;

    private static final float TEXT_SIZE = 9.5f;

    private Hud dragging;
    private Hud resizing;
    private Hud selected;
    private float dragOffsetX, dragOffsetY;

    /** 缩放开始时的未缩放尺寸与鼠标位置，用于按比例算新缩放。 */
    private float resizeBaseW, resizeBaseH;
    private float resizeStartX, resizeStartY;

    @Override
    public void initGui() {
        HudManager.editing = true;
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        // 背景模糊 + 压暗
        if (BlurRenderer.isAvailable()) {
            BlurRenderer.render(0f, 0f, this.width, this.height, 0f);
        }
        RenderUtil.drawRect(0f, 0f, this.width, this.height, 0x66000000);

        // 逐个画 HUD（编辑模式：全部显示，不跑 shouldShow）
        for (HudOption option : HudManager.INSTANCE.allOptions()) {
            Hud hud = option.getValue();
            if (hud == null) continue;
            hud.drawAll(true);
        }

        Hud hovered = hitHud(mouseX, mouseY, 0f);
        Hud focus = resizing != null ? resizing : dragging;

        // 高亮：选中 → 悬停 → 拖动/缩放中（后画的盖在上面）
        if (selected != null) drawHighlight(selected, COLOR_SELECTED, 1f);
        if (hovered != null && hovered != selected) drawHighlight(hovered, COLOR_HOVER, 1f);
        if (focus != null && focus != selected && focus != hovered) drawHighlight(focus, COLOR_ACTIVE, 1f);
        if (focus != null) drawHighlight(focus, COLOR_ACTIVE, 1.5f);

        // 缩放手柄
        Hud handleHud = focus != null ? focus : (selected != null ? selected : hovered);
        if (handleHud != null) drawResizeHandle(handleHud, focus == handleHud);

        // 顶部提示 + 选中 HUD 的名称 / 缩放
        drawStatusBar(selected != null ? selected : handleHud);
    }

    // ============================================================
    //  绘制辅助
    // ============================================================

    private void drawHighlight(Hud hud, int color, float thickness) {
        Position p = hud.position.getValue();
        if (p == null) return;
        float x = p.getX(), y = p.getY(), w = p.getWidth(), h = p.getHeight();
        if (w <= 0f || h <= 0f) return;
        RenderUtil.drawRoundedOutline(x - 2f, y - 2f, w + 4f, h + 4f, 4f, thickness, 0, color);
    }

    /** 右下角缩放手柄：一个贴着角的小圆角方块。 */
    private void drawResizeHandle(Hud hud, boolean active) {
        Position p = hud.position.getValue();
        if (p == null) return;
        float w = p.getWidth(), h = p.getHeight();
        if (w <= 0f || h <= 0f) return;
        float x = p.getX() + w - HANDLE_SIZE / 2f;
        float y = p.getY() + h - HANDLE_SIZE / 2f;
        int color = active ? COLOR_ACTIVE : COLOR_SELECTED;
        RenderUtil.drawRoundedRect(x, y, HANDLE_SIZE, HANDLE_SIZE, 2f,
                RenderUtil.setAlpha(color, active ? 0xFF : 0xB4));
        RenderUtil.drawRoundedOutline(x - 1.5f, y - 1.5f, HANDLE_SIZE + 3f, HANDLE_SIZE + 3f,
                3f, 1f, 0, RenderUtil.setAlpha(color, 0x66));
    }

    private void drawStatusBar(Hud infoHud) {
        float centerY = 12f;
        String hint = "HUD 编辑器 — 拖动移动 · 滚轮或右下角手柄缩放 · R 重置 · ESC 退出";
        RenderUtil.drawStringVCentered(hint, 10f, centerY, COLOR_TEXT, TEXT_SIZE,
                Fonts.SPACE_GROTESK_MEDIUM);

        if (infoHud == null) return;
        String info = labelOf(infoHud) + "   " + Math.round(infoHud.getScale() * 100f) + "%";
        float w = RenderUtil.getStringWidth(info, TEXT_SIZE, Fonts.SPACE_GROTESK_MEDIUM);
        RenderUtil.drawStringVCentered(info, this.width - 10f - w, centerY, COLOR_SELECTED,
                TEXT_SIZE, Fonts.SPACE_GROTESK_MEDIUM);
    }

    private static String labelOf(Hud hud) {
        for (HudOption option : HudManager.INSTANCE.allOptions()) {
            if (option.getValue() == hud) return option.getLabel();
        }
        return "HUD";
    }

    // ============================================================
    //  命中测试
    // ============================================================

    /** 从上往下找鼠标下的 HUD；slop 用于把手柄 / 小 HUD 的判定放宽。 */
    private Hud hitHud(float mouseX, float mouseY, float slop) {
        List<HudOption> options = HudManager.INSTANCE.allOptions();
        for (int i = options.size() - 1; i >= 0; i--) {
            Hud hud = options.get(i).getValue();
            if (hud == null) continue;
            Position p = hud.position.getValue();
            if (p == null) continue;
            float x = p.getX(), y = p.getY(), w = p.getWidth(), h = p.getHeight();
            if (w <= 0f || h <= 0f) continue;
            if (mouseX >= x - slop && mouseX <= x + w + slop
                    && mouseY >= y - slop && mouseY <= y + h + slop) {
                return hud;
            }
        }
        return null;
    }

    /** 右下角手柄抓取范围内的 HUD（优先于「点中本体」，否则永远拖不动角）。 */
    private Hud hitHandle(float mouseX, float mouseY) {
        List<HudOption> options = HudManager.INSTANCE.allOptions();
        for (int i = options.size() - 1; i >= 0; i--) {
            Hud hud = options.get(i).getValue();
            if (hud == null) continue;
            Position p = hud.position.getValue();
            if (p == null) continue;
            float w = p.getWidth(), h = p.getHeight();
            if (w <= 0f || h <= 0f) continue;
            float cx = p.getX() + w, cy = p.getY() + h;
            if (Math.abs(mouseX - cx) <= HANDLE_GRAB && Math.abs(mouseY - cy) <= HANDLE_GRAB) {
                return hud;
            }
        }
        return null;
    }

    private static float clampScale(float v) {
        return Math.max(MIN_SCALE, Math.min(MAX_SCALE, v));
    }

    // ============================================================
    //  鼠标
    // ============================================================

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        if (mouseButton != 0) return;

        // 1) 右下角手柄 → 缩放
        Hud corner = hitHandle(mouseX, mouseY);
        if (corner != null) {
            Position p = corner.position.getValue();
            if (p != null && p.getWidth() > 0f && p.getHeight() > 0f) {
                resizing = corner;
                selected = corner;
                float s = corner.getScale();
                resizeBaseW = p.getWidth() / s;
                resizeBaseH = p.getHeight() / s;
                resizeStartX = p.getX();
                resizeStartY = p.getY();
                return;
            }
        }

        // 2) HUD 本体 → 选中 + 拖动
        Hud hit = hitHud(mouseX, mouseY, 0f);
        if (hit != null) {
            Position p = hit.position.getValue();
            if (p != null) {
                dragging = hit;
                selected = hit;
                dragOffsetX = mouseX - p.getX();
                dragOffsetY = mouseY - p.getY();
            }
            return;
        }

        // 3) 空白：保留选中，滚轮仍能缩放
    }

    @Override
    protected void mouseClickMove(int mouseX, int mouseY, int clickedMouseButton, long timeSinceLastClick) {
        // 缩放：以开始时的左上角为不动点，让右下角跟着鼠标走
        if (resizing != null) {
            Position p = resizing.position.getValue();
            if (p != null && resizeBaseW > 0f && resizeBaseH > 0f) {
                float rx = (mouseX - resizeStartX) / resizeBaseW;
                float ry = (mouseY - resizeStartY) / resizeBaseH;
                resizing.setScale(clampScale((rx + ry) * 0.5f), true);
            }
            return;
        }

        if (dragging == null) return;
        Position p = dragging.position.getValue();
        if (p == null) return;

        float newX = mouseX - dragOffsetX;
        float newY = mouseY - dragOffsetY;
        // 限制在屏幕内
        newX = Math.max(0f, Math.min(this.width - p.getWidth(), newX));
        newY = Math.max(0f, Math.min(this.height - p.getHeight(), newY));
        p.setPosition(newX, newY, this.width, this.height);
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int state) {
        dragging = null;
        resizing = null;
    }

    // ============================================================
    //  滚轮缩放
    // ============================================================

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel == 0) return;

        int mouseX = Mouse.getEventX() * this.width / this.mc.displayWidth;
        int mouseY = this.height - Mouse.getEventY() * this.height / this.mc.displayHeight - 1;

        // 鼠标下的 HUD 优先；没有就缩放当前选中的（手柄 / 悬停判定偏一点也能改）
        Hud target = hitHud(mouseX, mouseY, 0f);
        if (target == null) target = selected;
        if (target == null) return;

        float ns = clampScale(target.getScale() + (wheel > 0 ? WHEEL_STEP : -WHEEL_STEP));
        target.setScale(ns, true);
        selected = target;
    }

    // ============================================================
    //  键盘
    // ============================================================

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (keyCode == Keyboard.KEY_ESCAPE) {
            HudManager.editing = false;
            this.mc.displayGuiScreen(dev.elysia.client.gui.clickgui.ClickGui.get());
            return;
        }
        if (keyCode == Keyboard.KEY_R && selected != null) {
            selected.resetPosition();
        }
    }

    @Override
    public void onGuiClosed() {
        HudManager.editing = false;
        // 保存配置（HUD 位置/缩放在 settings.json / hud.json）
        dev.elysia.client.module.ModuleManager.INSTANCE.save();
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
