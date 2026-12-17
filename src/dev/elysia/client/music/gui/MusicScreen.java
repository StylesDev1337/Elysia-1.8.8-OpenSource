package dev.elysia.client.music.gui;

import dev.elysia.client.music.Theme;
import dev.elysia.client.music.font.FontManager;
import dev.elysia.client.music.gui.component.impl.composed.CategorySidebar;
import dev.elysia.client.music.gui.component.impl.composed.NavigationComponent;
import dev.elysia.client.music.gui.component.impl.composed.PlayerComponent;
import dev.elysia.client.music.gui.component.impl.text.SearchComponent;
import dev.elysia.client.music.gui.page.Page;
import dev.elysia.client.music.gui.page.Pages;
import dev.elysia.client.music.util.render.ColorUtil;
import dev.elysia.client.music.util.render.RenderUtil;
import dev.elysia.client.music.util.render.ShaderUtil;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import org.lwjgl.input.Mouse;

import java.awt.Color;
import java.io.IOException;

public class MusicScreen extends GuiScreen {
    private final float topHeight = 30f;
    private final float width = 500f;
    private final float height = 340f;
    // 组件
    private final CategorySidebar categorySidebar = new CategorySidebar();
    private final PlayerComponent playerComponent = new PlayerComponent();
    private final NavigationComponent navigationComponent = new NavigationComponent();
    private final SearchComponent searchComponent = new SearchComponent();
    // 坐标
    private float x = 20f, y = 20f;
    private boolean centered = false;
    private final float[] closeHover = {0f};
    // 拖动
    private boolean isDragging = false;
    private int lastMouseX, lastMouseY;
    // 页面
    private Page currentPage = Pages.recommendPage;

    public Page getCurrentPage() {
        return currentPage;
    }

    @Override
    public void initGui() {
        if (!centered) {
            centered = true;
            ScaledResolution sr = new ScaledResolution(mc);
            x = Math.max(0f, (sr.getScaledWidth() - width) / 2f);
            y = Math.max(0f, (sr.getScaledHeight() - height) / 2f);
        }
    }

    public void changePage(Page newPage, boolean reverse) {
        if (newPage == currentPage) return;
        if (currentPage.getParent() != newPage) {
            newPage.setParent(currentPage);
        }
        if (newPage.getChild() != currentPage) {
            currentPage.setChild(newPage);
        }
        newPage.onOpen(reverse);
        currentPage.onClose(reverse);
        currentPage = newPage;
        navigationComponent.onChangePage();
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        // 处理拖动
        if (isDragging) {
            x += mouseX - lastMouseX;
            y += mouseY - lastMouseY;
            lastMouseX = mouseX;
            lastMouseY = mouseY;
        }

        // 柔和外阴影 + 毛玻璃面板 + 渐变，圆角统一放大到 10，观感更现代
        dev.elysia.client.nvg.render.RenderUtil.drawDropShadow(x, y, width, height, 10f, 2f, 10f, 0x7A000000);
        dev.elysia.client.nvg.render.RenderUtil.drawBlurBackground(x, y, width, height, 10f, 0x00000000);
        ShaderUtil.drawGradientVertical(x, y, width, height, 10f,
                ColorUtil.applyOpacity(Theme.windowTopAnim.getOutput(), 0.82f),
                ColorUtil.applyOpacity(Theme.windowBottom, 0.55f));
        dev.elysia.client.nvg.render.RenderUtil.drawRoundedOutline(x, y, width, height, 10f, 1f,
                0, 0x2EFFFFFF);

        // 更新组件坐标
        categorySidebar.update(x, y + topHeight, 40, height - topHeight, mouseX, mouseY);
        currentPage.update(x + 45f, y + topHeight + 5f, width - 50f, height - topHeight - 10f, mouseX, mouseY);
        playerComponent.update(x + width / 2f - 175f, y + height - 50f, 350f, 35f, mouseX, mouseY);
        navigationComponent.update(x + 10f, y + 10f, 35f, 18f, mouseX, mouseY);
        searchComponent.update(x + 50f, y + 10f, 85f, 13f, mouseX, mouseY);

        // 避免叠加交互
        if (categorySidebar.isHovering()) {
            playerComponent.setHovering(false);
            currentPage.disableHovering();
        }

        if (playerComponent.isHovering()) {
            currentPage.disableHovering();
        }

        // 顶栏分隔线，让层次更清晰
        dev.elysia.client.nvg.render.RenderUtil.drawRect(x + 8f, y + topHeight - 1f, width - 16f, 1f, 0x1AFFFFFF);

        // 绘制当前页面
        currentPage.render();
        currentPage.handleScroll();

        // 绘制组件（播放条底板在播放器之前绘制）
        dev.elysia.client.nvg.render.RenderUtil.drawRoundedRect(x + width / 2f - 181f, y + height - 54f, 362f, 43f, 9f, 0x24FFFFFF);
        playerComponent.render();
        categorySidebar.render();
        navigationComponent.render();
        searchComponent.render();
        drawTitleBar(mouseX, mouseY);
    }

    /** 顶栏右侧标题与关闭按钮（左侧留给导航/搜索组件）。 */
    private void drawTitleBar(int mouseX, int mouseY) {
        float closeX = x + width - 22f;
        float closeY = y + 9f;
        boolean overClose = RenderUtil.hovering(mouseX, mouseY, closeX - 3f, closeY - 3f, 16f, 16f);
        closeHover[0] += ((overClose ? 1f : 0f) - closeHover[0]) * 0.25f;

        if (closeHover[0] > 0.01f) {
            dev.elysia.client.nvg.render.RenderUtil.drawRoundedRect(
                    closeX - 3f, closeY - 3f, 16f, 16f, 5f,
                    dev.elysia.client.nvg.render.RenderUtil.withAlpha(0xFFFF5C5C, 0.20f * closeHover[0]));
        }
        int crossColor = dev.elysia.client.nvg.render.RenderUtil.withAlpha(0xFFFFFFFF, 0.35f + 0.65f * closeHover[0]);
        dev.elysia.client.nvg.render.RenderUtil.drawLine(closeX + 1f, closeY + 1f, closeX + 9f, closeY + 9f, 1f, crossColor);
        dev.elysia.client.nvg.render.RenderUtil.drawLine(closeX + 9f, closeY + 1f, closeX + 1f, closeY + 9f, 1f, crossColor);

        FontManager.poppins(11).drawString("MUSIC PLAYER", x + width - 92f, y + 10f, 0x66FFFFFF);
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int state) {
        if (isDragging) isDragging = false;

        // 组件
        categorySidebar.mouseReleased(mouseX, mouseY, state);
        playerComponent.mouseReleased(mouseX, mouseY, state);

        // 当前页面
        currentPage.mouseReleased(mouseX, mouseY, state);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        if (!RenderUtil.hovering(mouseX, mouseY, x, y, width, height)) return;

        // 右上角关闭按钮
        float closeX = x + width - 22f;
        float closeY = y + 9f;
        if (mouseButton == 0 && RenderUtil.hovering(mouseX, mouseY, closeX - 3f, closeY - 3f, 16f, 16f)) {
            mc.displayGuiScreen(null);
            return;
        }

        if (RenderUtil.hovering(mouseX, mouseY, x, y, width, topHeight) && mouseButton == 0) {
            isDragging = true;
            lastMouseX = mouseX;
            lastMouseY = mouseY;
        }

        // 组件
        categorySidebar.mouseClicked(mouseX, mouseY, mouseButton);
        playerComponent.mouseClicked(mouseX, mouseY, mouseButton);
        navigationComponent.mouseClicked(mouseX, mouseY, mouseButton);
        searchComponent.mouseClicked(mouseX, mouseY, mouseButton);

        // 当前页面
        if (RenderUtil.hovering(mouseX, mouseY, currentPage.getX(), currentPage.getY(), currentPage.getWidth(), currentPage.getHeight())) {
            currentPage.mouseClicked(mouseX, mouseY, mouseButton);
        }
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            Scrollable.pushScroll(wheel > 0 ? 1 : -1);
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        super.keyTyped(typedChar, keyCode);
        searchComponent.keyTyped(typedChar, keyCode);
    }
}
