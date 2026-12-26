package dev.elysia.client.gui.clickgui;

import dev.elysia.client.nvg.font.Fonts;
import dev.elysia.client.command.impl.ConfigCommand;
import dev.elysia.client.config.ModuleConfigStore;
import dev.elysia.client.module.ModuleManager;
import dev.elysia.client.module.impl.render.HUD;
import dev.elysia.client.nvg.render.BlurRenderer;
import dev.elysia.client.nvg.render.RenderUtil;
import dev.elysia.client.util.notification.NotificationManager;
import org.lwjgl.input.Keyboard;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * ClickGui 的 Configs 面板（承接原 OneConfig ConfigsPage 的预设管理）。
 *
 * <p>左键加载预设、右键删除；New 创建当前配置快照、Save 立即落盘、Open 打开配置文件夹。
 * 所有读写复用 {@link ModuleConfigStore}，与 {@code .config} 指令完全一致。
 */
public class ConfigsPanel extends Scrollable {

    public static final float PANEL_WIDTH = 170f;
    private static final float HEADER = 22f;
    private static final float RADIUS = 8f;
    private static final float LIST_ROW = 16f;
    private static final float BTN_H = 16f;
    private static final float BTN_GAP = 4f;

    private final List<String> entries = new ArrayList<String>();
    private float height = 300f;
    private float listViewportTop;
    private float listViewportBottom;
    private float listTop;

    private boolean creating = false;
    private String draft = "";

    public ConfigsPanel(float x, float y) {
        this.x = x;
        this.y = y;
        this.width = PANEL_WIDTH;
        refresh();
    }

    public void refresh() {
        entries.clear();
        entries.add("modules.json");
        entries.addAll(ModuleConfigStore.INSTANCE.listPresetFiles());
    }

    public void update(int mouseX, int mouseY) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        this.hovering = hovering(mouseX, mouseY, x, y, width, height);
        height = 300f;

        float rowsH = entries.size() * LIST_ROW;
        float viewH = Math.max(20f, height - HEADER - 2f * (BTN_H + BTN_GAP) - (creating ? 24f : 0f) - 12f);
        maxScroll = Math.max(0f, rowsH - viewH);
        clampScroll();
        listViewportTop = y + HEADER + (creating ? 24f : 0f) + 2f * (BTN_H + BTN_GAP) + 6f;
        listViewportBottom = listViewportTop + viewH;
        listTop = listViewportTop + getScroll();
    }

    public void render() {
        int accent = HUD.accentColor();
        if (BlurRenderer.isAvailable()) {
            BlurRenderer.render(x, y, width, height, RADIUS);
        }
        RenderUtil.drawDropShadow(x, y, width, height, 2f, 1.5f, RADIUS, 0x40000000);
        RenderUtil.drawRoundedRect(x, y, width, height, RADIUS, HUD.panelBg());
        RenderUtil.drawRoundedOutline(x, y, width, height, RADIUS, 1f, 0, 0x33FFFFFF);

        RenderUtil.drawRoundedRect(x + 8f, y + 7f, 2.5f, HEADER - 14f, 1.25f, accent);
        RenderUtil.drawStringVCentered("Configs", x + 15f, y + HEADER / 2f,
                0xFFF2F2F2, 11f, Fonts.SPACE_GROTESK_BOLD);
        RenderUtil.drawRect(x + 8f, y + HEADER - 1f, width - 16f, 1f, HUD.tint(0x20));

        float bx = x + 8f;
        float bw = width - 16f;
        float by = y + HEADER + 6f;

        if (creating) {
            RenderUtil.drawRoundedRect(bx, by, bw, 18f, 4f, HUD.tint(0x18));
            RenderUtil.drawRoundedOutline(bx, by, bw, 18f, 4f, 1f, 0, RenderUtil.withAlpha(accent, 0.6f));
            String shown = draft.isEmpty() ? "file name..." : draft;
            RenderUtil.drawStringVCentered(shown, bx + 6f, by + 9f,
                    draft.isEmpty() ? 0x80FFFFFF : 0xFFF2F2F2, 10f, Fonts.SPACE_GROTESK_MEDIUM);
            by += 24f;
        }

        float halfW = bw / 2f - 2f;
        drawButton(bx, by, halfW, BTN_H, "Save", accent, hoverButton(bx, by, halfW, BTN_H));
        drawButton(bx + halfW + 4f, by, halfW, BTN_H, "New", accent, hoverButton(bx + halfW + 4f, by, halfW, BTN_H));
        by += BTN_H + BTN_GAP;
        drawButton(bx, by, bw, BTN_H, "Open Folder", accent, hoverButton(bx, by, bw, BTN_H));
        by += BTN_H + BTN_GAP;

        String current = ModuleConfigStore.INSTANCE.currentSaveTargetName();
        RenderUtil.drawStringVCentered("Active: " + current, bx, by + 7f,
                0xFF9A9A9A, 9f, Fonts.SPACE_GROTESK_MEDIUM);

        RenderUtil.enableScissor(x + 1f, listViewportTop, width - 2f,
                Math.max(1f, listViewportBottom - listViewportTop));
        String active = ModuleConfigStore.INSTANCE.currentSaveTargetName();
        for (int i = 0; i < entries.size(); i++) {
            float ry = listTop + i * LIST_ROW;
            if (ry + LIST_ROW < listViewportTop || ry > listViewportBottom) continue;
            String name = entries.get(i);
            boolean isActive = name.equalsIgnoreCase(active);
            if (hovering(mouseX, mouseY, bx, ry, bw, LIST_ROW)) {
                RenderUtil.drawRoundedRect(bx, ry, bw, LIST_ROW, 3f, HUD.tint(0x1A));
            }
            RenderUtil.drawRoundedRect(bx + 3f, ry + 5f, 2f, 6f, 1f, isActive ? accent : 0x44FFFFFF);
            RenderUtil.drawStringVCentered(name, bx + 9f, ry + LIST_ROW / 2f,
                    isActive ? accent : 0xFFD6D6D6, 10f, Fonts.SPACE_GROTESK_MEDIUM);
        }
        RenderUtil.disableScissor();

        if (maxScroll > 0.5f) {
            float viewH = Math.max(10f, listViewportBottom - listViewportTop - 4f);
            float thumbH = Math.max(12f, viewH * (viewH / (entries.size() * LIST_ROW)));
            float travel = Math.max(0f, viewH - thumbH);
            float progress = Math.max(0f, Math.min(1f, (-getScroll()) / maxScroll));
            float barX = x + width - 4f;
            RenderUtil.drawRoundedRect(barX, listViewportTop, 2f, viewH, 1f, HUD.tint(0x18));
            RenderUtil.drawRoundedRect(barX, listViewportTop + travel * progress, 2f, thumbH, 1f, accent);
        }
    }

    private void drawButton(float bx, float by, float bw, float bh, String text,
                            int accent, boolean hover) {
        RenderUtil.drawRoundedRect(bx, by, bw, bh, 4f,
                hover ? RenderUtil.withAlpha(accent, 0.25f) : HUD.tint(0x14));
        RenderUtil.drawStringVCentered(text, bx + 6f, by + bh / 2f,
                hover ? accent : 0xFFDCDCDC, 10f, Fonts.SPACE_GROTESK_MEDIUM);
    }

    private boolean hoverButton(float bx, float by, float bw, float bh) {
        return hovering(mouseX, mouseY, bx, by, bw, bh);
    }

    public void scroll(int mouseX, int mouseY, int wheel) {
        if (hovering(mouseX, mouseY, x, y, width, height)) handleScroll(wheel);
    }

    public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        if (!hovering(mouseX, mouseY, x, y, width, height)) return;
        float bx = x + 8f;
        float bw = width - 16f;
        float by = y + HEADER + 6f;
        if (creating) by += 24f;

        float halfW = bw / 2f - 2f;
        if (mouseY >= by && mouseY <= by + BTN_H && mouseButton == 0) {
            if (hoverButton(bx, by, halfW, BTN_H)) {
                ModuleManager.INSTANCE.save();
                NotificationManager.INSTANCE.sendSuccess("Config",
                        "Saved to " + ModuleConfigStore.INSTANCE.currentSaveTargetName(), 2500);
                return;
            }
            if (hoverButton(bx + halfW + 4f, by, halfW, BTN_H)) {
                creating = true;
                draft = "";
                return;
            }
            return;
        }
        by += BTN_H + BTN_GAP;
        if (mouseY >= by && mouseY <= by + BTN_H) {
            if (mouseButton == 0 && hoverButton(bx, by, bw, BTN_H)) {
                ConfigCommand.openConfigFolder();
            }
            return;
        }

        if (mouseY < listViewportTop || mouseY > listViewportBottom) return;
        int idx = (int) ((mouseY - listTop) / LIST_ROW);
        if (idx < 0 || idx >= entries.size()) return;
        String name = entries.get(idx);
        if (mouseButton == 0) {
            ModuleConfigStore.LoadResult result = ModuleConfigStore.INSTANCE.loadPresetFile(name);
            if (result.success) {
                NotificationManager.INSTANCE.sendSuccess("Config", result.message, 3500);
            } else {
                NotificationManager.INSTANCE.sendWarn("Config", result.message, 4500);
            }
            refresh();
        } else if (mouseButton == 1 && !"modules.json".equalsIgnoreCase(name)) {
            if (ModuleConfigStore.INSTANCE.deletePreset(name)) {
                NotificationManager.INSTANCE.sendInfo("Config", "Deleted " + name, 2500);
                refresh();
            } else {
                NotificationManager.INSTANCE.sendWarn("Config", "Could not delete " + name, 3000);
            }
        }
    }

    public boolean keyTyped(char c, int keyCode) {
        if (!creating) return false;
        if (keyCode == Keyboard.KEY_RETURN) {
            creating = false;
            if (!draft.trim().isEmpty()) {
                ModuleConfigStore.LoadResult result = ModuleConfigStore.INSTANCE.createPreset(draft.trim());
                if (result.success) {
                    NotificationManager.INSTANCE.sendSuccess("Config", result.message, 3500);
                } else {
                    NotificationManager.INSTANCE.sendWarn("Config", result.message, 4500);
                }
                refresh();
            }
            draft = "";
            return true;
        }
        if (keyCode == Keyboard.KEY_ESCAPE) {
            creating = false;
            draft = "";
            return true;
        }
        if (keyCode == Keyboard.KEY_BACK && !draft.isEmpty()) {
            draft = draft.substring(0, draft.length() - 1);
            return true;
        }
        if (Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == '.' || c == ' ') {
            if (draft.length() < 48) draft += c;
            return true;
        }
        return false;
    }

    public void mouseClickMove(int mouseX, int mouseY, int clickedMouseButton) {}
    public void mouseReleased(int mouseX, int mouseY, int state) {}
}
