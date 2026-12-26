package dev.elysia.client.gui;

import dev.elysia.client.ElysiaClient;
import dev.elysia.client.gui.GuiAccounts;
import dev.elysia.client.gui.ModernMultiplayer;
import dev.elysia.client.nvg.font.Font;
import dev.elysia.client.nvg.font.Fonts;
import dev.elysia.client.nvg.render.RenderUtil;
import dev.elysia.client.util.client.SmoothFloat;
import net.minecraft.client.gui.GuiOptions;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiSelectWorld;
import net.minecraft.client.gui.GuiLanguage;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * Elysia 自定义主菜单（Xylitol 风格）：壁纸 + 标题 + 一排按钮。
 */
public class CustomMainMenu extends GuiScreen {

    private final SmoothFloat display = new SmoothFloat(0f, 8f);
    private final List<MenuButton> buttons = Arrays.asList(
            new MenuButton("Single"),
            new MenuButton("Multi"),
            new MenuButton("Accounts"),
            new MenuButton("Options"),
            new MenuButton("Exit")
    );

    private static final float BUTTON_W = 54f;
    private static final float BUTTON_H = 26f;
    private static final float BUTTON_GAP = 5f;
    private static final float TITLE_SIZE = 22f;
    private static final Font TITLE_FONT = Fonts.SPACE_GROTESK_BOLD;

    private boolean closing = false;

    public CustomMainMenu() {
        bindActions();
    }

    private void bindActions() {
        buttons.get(0).clickAction = () -> mc.displayGuiScreen(new GuiSelectWorld(this));
        buttons.get(1).clickAction = () -> mc.displayGuiScreen(new ModernMultiplayer(this));
        buttons.get(2).clickAction = () -> mc.displayGuiScreen(new GuiAccounts(this));
        buttons.get(3).clickAction = () -> mc.displayGuiScreen(new GuiOptions(this, mc.gameSettings));
        buttons.get(4).clickAction = () -> mc.shutdown();
    }

    @Override
    public void initGui() {
        closing = false;
        display.update(1f);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        // 1) 壁纸
        ElysiaClient.INSTANCE.wallpaperEngine.render(this.width, this.height);

        // ★ 2) 壁纸之上盖一层 blur（GL 队列，在 NanoVG 帧前执行；圆角 0 = 全屏直角）
        if (dev.elysia.client.nvg.render.BlurRenderer.isAvailable()) {
            dev.elysia.client.nvg.NanoVGQueue.gl(() ->
                    dev.elysia.client.nvg.render.BlurRenderer.render(0f, 0f, this.width, this.height, 0f));
        }

        // 3) 整体淡入
        display.update(closing ? 0f : 1f);
        float show = display.get();
        if (show <= 0.01f) return;

        // 4) 按钮排布：水平居中一行
        int n = buttons.size();
        float totalW = n * BUTTON_W + (n - 1) * BUTTON_GAP;
        float startX = (this.width - totalW) / 2f;
        float btnY = this.height / 2f + 10f;

        // ★ 5) 标题改为 newlogo.svg（SVG logo 居中在标题位置）
        float logoSize = 46f;                       // SVG 尺寸（按你 logo 比例调，正方形就 size×size）
        float logoX = (this.width - logoSize) / 2f;
        float logoY = this.height / 2f - BUTTON_H - 60f;
        RenderUtil.drawSvg("newlogo.svg", logoX, logoY, logoSize, logoSize,
                (alpha(show, 255) << 24) | 0xFFFFFF);

        // 6) 按钮组底板（半透明 + 柔和投影，无描边）
        float panelW = totalW + 16f;
        float panelH = BUTTON_H + 12f;
        float panelX = (this.width - panelW) / 2f;
        float panelY = btnY - 6f;
        RenderUtil.drawDropShadow(panelX, panelY, panelW, panelH, 12f, 2f, 6f,
                (alpha(show, 0x6E) << 24));
        RenderUtil.drawRoundedRectWithBlur(panelX, panelY, panelW, panelH, 6f,
                (alpha(show, 0x66) << 24) | 0x202020);

        // 7) 画按钮
        for (int i = 0; i < n; i++) {
            MenuButton b = buttons.get(i);
            b.setBounds(startX + i * (BUTTON_W + BUTTON_GAP), btnY, BUTTON_W, BUTTON_H);
            b.update(mouseX, mouseY, show > 0.5f);
            b.draw(mouseX, mouseY);
        }
    }

    private static int alpha(float show, int base) {
        return Math.max(0, Math.min(255, (int) (show * base)));
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        for (MenuButton b : buttons) {
            b.mouseClicked(mouseX, mouseY, mouseButton);
        }
        super.mouseClicked(mouseX, mouseY, mouseButton);
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (keyCode == 1) {   // ESC 关闭（对齐 Xylitol 的 keyCode == -1，1.8.8 是 1）
            this.mc.displayGuiScreen(null);
        }
    }

    @Override
    public void onGuiClosed() {
        closing = true;
        for (MenuButton b : buttons) b.onClose();
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}