package dev.elysia.client.gui.clickgui;

import dev.elysia.client.nvg.font.Fonts;
import dev.elysia.client.gui.clickgui.anim.CustomAnimation;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.ModuleManager;
import dev.elysia.client.module.impl.render.HUD;
import dev.elysia.client.nvg.render.BlurRenderer;
import dev.elysia.client.nvg.render.RenderUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * ClickGui 分类面板：10% 黑 + blur + drop shadow + 动态主题色，
 * 圆角胶囊风格，与通知 / 水印 / 背包背景统一。
 */
public class CategoryPanel extends Scrollable {

    private static final float HEADER = 22f;
    private static final float MAX_HEIGHT = 300f;
    private static final float BOTTOM_PAD = 6f;
    public static final float PANEL_WIDTH = 132f;
    private static final float RADIUS = 8f;

    private final Category category;
    private final String title;
    private final List<ModuleButton> buttons = new ArrayList<ModuleButton>();
    private final List<ModuleButton> visible = new ArrayList<ModuleButton>();
    private final CustomAnimation heightAnimation = new CustomAnimation(300, 0, 0);

    private float contentHeight;
    private String filter = "";

    public CategoryPanel(Category category, float x, float y) {
        this.category = category;
        this.title = capitalizeFirstLetter(category.name());
        this.x = x;
        this.y = y;
        this.width = PANEL_WIDTH;
        this.height = 0f;

        List<Module> modules = new ArrayList<Module>(ModuleManager.INSTANCE.inCategory(category));
        Collections.sort(modules, new Comparator<Module>() {
            @Override
            public int compare(Module a, Module b) {
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        for (Module module : modules) {
            buttons.add(new ModuleButton(module));
        }
    }

    private static String capitalizeFirstLetter(String s) {
        if (s == null || s.isEmpty()) return "";
        return Character.toUpperCase(s.charAt(0)) + s.substring(1).toLowerCase(Locale.ROOT);
    }

    public Category getCategory() { return category; }
    public void setFilter(String filter) { this.filter = filter == null ? "" : filter.toLowerCase(Locale.ROOT); }

    public boolean isListeningBind() {
        for (ModuleButton b : buttons) if (b.isListeningBind()) return true;
        return false;
    }

    public void cancelBindListen() {
        for (ModuleButton b : buttons) b.cancelBindListen();
    }

    // ============================================================
    //  更新 / 渲染
    // ============================================================

    public void update(int mouseX, int mouseY) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        this.hovering = hovering(mouseX, mouseY, x, y, width, Math.max(height, 1f));

        visible.clear();
        float content = 0f;
        for (ModuleButton button : buttons) {
            if (!filter.isEmpty() && !button.getModule().getName().toLowerCase(Locale.ROOT).contains(filter)) {
                continue;
            }
            visible.add(button);
            content += button.getTotalHeight();
        }
        if (filter.isEmpty()) content += 4f;
        contentHeight = content;

        float full = HEADER + content + BOTTOM_PAD;
        float target = Math.max(HEADER + 6f, full);
        if (target > MAX_HEIGHT) target = MAX_HEIGHT;
        heightAnimation.setEndPoint(target);
        height = (float) heightAnimation.getOutput();
        if (height < 0f) height = 0f;

        maxScroll = Math.max(0f, full - height);
        clampScroll();
        float scroll = getScroll();

        float cy = y + HEADER + scroll;
        float bx = x + 5f;
        float bw = width - 10f;
        for (ModuleButton button : visible) {
            button.update(bx, cy, bw, ModuleButton.HEIGHT, mouseX, mouseY);
            cy += button.getTotalHeight();
        }
    }

    public void render() {
        if (height <= 0.5f) return;
        int accent = HUD.accentColor();

        // 同步模糊，避免帧末把面板上的文字一起糊掉
        if (BlurRenderer.isAvailable() && height > 4f) {
            BlurRenderer.render(x, y, width, height, RADIUS);
        }
        RenderUtil.drawDropShadow(x, y, width, height, 2f, 1.5f, RADIUS, 0x40000000);
        // 主题底色：Dark 10% 黑 / Light 10% 白（blur 已在上面同步执行）
        RenderUtil.drawRoundedRect(x, y, width, height, RADIUS, HUD.panelBg());
//        RenderUtil.drawDropShadow(x, y, width, height, 1.3f, 1f, RADIUS, 0x33FFFFFF);

        // 标题：左侧主题色竖条 + 名称 + 分隔线
//        RenderUtil.drawRoundedRect(x + 8f, y + 7f, 2.5f, HEADER - 14f, 1.25f, accent);
        RenderUtil.drawStringVCentered(title, x + 15f, y + HEADER / 2f,
                0xFFF2F2F2, 11f, Fonts.SPACE_GROTESK_BOLD);
        RenderUtil.drawRect(x + 8f, y + HEADER - 1f, width - 16f, 1f, HUD.tint(0x20));

        RenderUtil.enableScissor(x + 1f, y + HEADER, width - 2f, height - HEADER - 1f);
        for (ModuleButton button : visible) {
            if (button.getY() + button.getTotalHeight() >= y + HEADER && button.getY() <= y + height) {
                button.render();
            }
        }
        RenderUtil.disableScissor();

        if (maxScroll > 0.5f) {
            float viewH = height - HEADER - 6f;
            if (viewH > 4f) {
                float full = HEADER + contentHeight + BOTTOM_PAD;
                float thumbH = Math.max(12f, viewH * (height / full));
                float travel = viewH - thumbH;
                float progress = Math.max(0f, Math.min(1f, (-getScroll()) / maxScroll));
                float barX = x + width - 4f;
                float barY = y + HEADER + 3f;
                RenderUtil.drawRoundedRect(barX, barY, 2f, viewH, 1f, HUD.tint(0x18));
                RenderUtil.drawRoundedRect(barX, barY + travel * progress, 2f, thumbH, 1f, accent);
            }
        }
    }

    // ============================================================
    //  输入
    // ============================================================

    public void scroll(int mouseX, int mouseY, int wheel) {
        if (height <= 0.5f) return;
        if (hovering(mouseX, mouseY, x, y, width, height)) handleScroll(wheel);
    }

    public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        if (height <= 0.5f) return;
        if (!hovering(mouseX, mouseY, x, y, width, height)) return;
        if (mouseY < y + HEADER) return;
        for (ModuleButton button : visible) {
            float top = button.getY();
            float bottom = top + Math.max(button.getTotalHeight(), ModuleButton.HEIGHT);
            if (mouseY >= top && mouseY <= bottom) {
                button.mouseClicked(mouseX, mouseY, mouseButton);
                return;
            }
        }
    }

    public void mouseClickMove(int mouseX, int mouseY, int clickedMouseButton) {
        for (ModuleButton button : visible) button.mouseClickMove(mouseX, mouseY, clickedMouseButton);
    }

    public void mouseReleased(int mouseX, int mouseY, int state) {
        for (ModuleButton button : visible) button.mouseReleased(mouseX, mouseY, state);
    }

    public boolean keyTyped(int keyCode) {
        for (ModuleButton button : buttons) {
            if (button.keyTyped(keyCode)) return true;
        }
        return false;
    }
}
