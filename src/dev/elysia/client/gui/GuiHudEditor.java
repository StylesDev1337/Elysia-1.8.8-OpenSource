package dev.elysia.client.gui;

import dev.elysia.client.hud.Hud;
import dev.elysia.client.hud.HudManager;
import dev.elysia.client.hud.Position;
import dev.elysia.client.nvg.font.Fonts;
import dev.elysia.client.nvg.render.BlurRenderer;
import dev.elysia.client.nvg.render.RenderUtil;
import lombok.var;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.io.IOException;

/**
 * HUD 编辑界面：拖动改位置、滚轮改缩放、R 重置当前 HUD、ESC 退出。
 */
public class GuiHudEditor extends GuiScreen {

    private Hud dragging;
    private float dragOffsetX, dragOffsetY;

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
        for (dev.elysia.client.config.option.HudOption option : HudManager.INSTANCE.allOptions()) {
            Hud hud = option.getValue();
            if (hud == null) continue;
            hud.drawAll(true);
        }

        // 拖动中的 HUD 画一圈高亮
        if (dragging != null) {
            Position p = dragging.position.getValue();
            if (p != null) {
                float x = p.getX();
                float y = p.getY();
                float w = p.getWidth();
                float h = p.getHeight();
                RenderUtil.drawRoundedOutline(x - 2f, y - 2f, w + 4f, h + 4f, 4f, 1f, 0,
                        0xFFFFCC33);
            }
        }

        // 顶部提示
        RenderUtil.drawStringVCentered("HUD Editor — Drag to move · Wheel to scale · R to reset · ESC to exit",
                this.width / 2f - 200f, 12f, 0xFFFFFFFF, 10f, Fonts.SPACE_GROTESK_MEDIUM);
    }

    // ============================================================
    //  鼠标
    // ============================================================

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        if (mouseButton != 0) return;

        // 找到鼠标下的 HUD（从后往前，优先上层）
        var options = HudManager.INSTANCE.allOptions();
        for (int i = options.size() - 1; i >= 0; i--) {
            Hud hud = options.get(i).getValue();
            if (hud == null) continue;
            Position p = hud.position.getValue();
            if (p == null) continue;

            float x = p.getX(), y = p.getY(), w = p.getWidth(), h = p.getHeight();
            if (mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h) {
                dragging = hud;
                dragOffsetX = mouseX - x;
                dragOffsetY = mouseY - y;
                return;
            }
        }
    }

    @Override
    protected void mouseClickMove(int mouseX, int mouseY, int clickedMouseButton, long timeSinceLastClick) {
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

        // 鼠标悬停的 HUD 缩放
        var options = HudManager.INSTANCE.allOptions();
        for (int i = options.size() - 1; i >= 0; i--) {
            Hud hud = options.get(i).getValue();
            if (hud == null) continue;
            Position p = hud.position.getValue();
            if (p == null) continue;
            float x = p.getX(), y = p.getY(), w = p.getWidth(), h = p.getHeight();
            if (mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h) {
                float s = hud.getScale();
                float ns = Math.max(0.2f, Math.min(5f, s + (wheel > 0 ? 0.1f : -0.1f)));
                hud.setScale(ns, true);
                return;
            }
        }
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
        if (keyCode == Keyboard.KEY_R && dragging != null) {
            dragging.resetPosition();
            return;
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