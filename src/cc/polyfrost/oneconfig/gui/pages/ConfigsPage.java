package cc.polyfrost.oneconfig.gui.pages;

import cc.polyfrost.oneconfig.gui.OneConfigGui;
import cc.polyfrost.oneconfig.gui.elements.BasicButton;
import cc.polyfrost.oneconfig.gui.elements.text.TextInputField;
import cc.polyfrost.oneconfig.internal.assets.Colors;
import cc.polyfrost.oneconfig.internal.assets.SVGs;
import cc.polyfrost.oneconfig.libs.universal.UKeyboard;
import cc.polyfrost.oneconfig.renderer.NanoVGHelper;
import cc.polyfrost.oneconfig.renderer.font.Fonts;
import cc.polyfrost.oneconfig.utils.InputHandler;
import dev.elysia.client.util.notification.NotificationManager;
import cc.polyfrost.oneconfig.utils.color.ColorPalette;
import dev.elysia.client.command.impl.ConfigCommand;
import dev.elysia.client.config.ModuleConfigStore;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.ModuleManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * OneConfigGui "Configs" 分类页，直接对接 Elysia 自研的 {@link ModuleConfigStore}。
 *
 * <p>主配置 modules.json 与 Elysia/ 下的预设文件共用同一份模块设置格式；
 * 加载预设、保存当前配置、新建/删除预设、打开配置目录、从磁盘重载全部走
 * ModuleConfigStore，和 {@code .config} 命令保持同一套语义（包括保存目标切换）。
 */
public class ConfigsPage extends Page {

    private static final ColorPalette DARK_BTN = new ColorPalette(0x661A1A1A, 0x802A2A2A, 0x66111111);
    private static final ColorPalette ACCENT_BTN = new ColorPalette(0xCC3B63C8, 0xE04C78E8, 0xB03055B4);

    static {
        applyTheme();
        cc.polyfrost.oneconfig.internal.assets.Theme.addListener(ConfigsPage::applyTheme);
    }

    static void applyTheme() {
        boolean bright = cc.polyfrost.oneconfig.internal.assets.Theme.isBright();
        if (bright) {
            DARK_BTN.set(0x66E8EBF0, 0x80D5DAE2, 0x66F2F4F7);
        } else {
            DARK_BTN.set(0x661A1A1A, 0x802A2A2A, 0x66111111);
        }
    }

    private static int cardBg() {
        return cc.polyfrost.oneconfig.internal.assets.Theme.isBright() ? 0x66FFFFFF : 0x66161A22;
    }

    private static int cardBgHover() {
        return cc.polyfrost.oneconfig.internal.assets.Theme.isBright() ? 0x80E8ECF2 : 0x801E2430;
    }

    private static int cardBgActive() {
        return cc.polyfrost.oneconfig.internal.assets.Theme.isBright() ? 0x66D6E4FF : 0x6620304E;
    }

    private static final String MAIN_CONFIG = "modules.json";
    private static final float CARD_X = 24f;
    private static final float CARD_W = 1008f;
    private static final float CARD_H = 64f;
    private static final float CARD_GAP = 12f;

    private final BasicButton saveButton = new BasicButton(240, 40, "Save Current", SVGs.CHECK_CIRCLE, null, BasicButton.ALIGNMENT_LEFT, ACCENT_BTN);
    private final BasicButton newButton = new BasicButton(240, 40, "New Preset", SVGs.NOTE_PENCIL_BOLD, null, BasicButton.ALIGNMENT_LEFT, DARK_BTN);
    private final BasicButton folderButton = new BasicButton(240, 40, "Open Config Folder", SVGs.POP_OUT, null, BasicButton.ALIGNMENT_LEFT, DARK_BTN);
    private final BasicButton reloadButton = new BasicButton(240, 40, "Reload from Disk", SVGs.ARROWS_CLOCKWISE_BOLD, null, BasicButton.ALIGNMENT_LEFT, DARK_BTN);
    private final BasicButton createButton = new BasicButton(120, 40, "Create", null, null, BasicButton.ALIGNMENT_CENTER, ACCENT_BTN);
    private final BasicButton cancelButton = new BasicButton(120, 40, "Cancel", null, null, BasicButton.ALIGNMENT_CENTER, DARK_BTN);
    private final TextInputField nameField = new TextInputField(420, 40, "preset name (e.g. pvp.json)", false, false, SVGs.CONFIGS, 10f);

    private final List<String> entries = new ArrayList<>();
    private long lastRefresh = -1L;
    private boolean creating = false;

    public ConfigsPage() {
        super("Configs");
        saveButton.setClickAction(this::saveCurrent);
        newButton.setClickAction(() -> {
            creating = !creating;
            nameField.setInput("");
        });
        folderButton.setClickAction(ConfigCommand::openConfigFolder);
        reloadButton.setClickAction(this::reloadFromDisk);
        createButton.setClickAction(this::createPreset);
        cancelButton.setClickAction(() -> creating = false);
        refresh();
    }

    @Override
    public void draw(long vg, int x, int y, InputHandler inputHandler) {
        final NanoVGHelper h = NanoVGHelper.INSTANCE;
        if (System.currentTimeMillis() - lastRefresh > 500L) refresh();

        h.drawText(vg, "Configs", x + 24, y + 44, Colors.WHITE, 24f, Fonts.SEMIBOLD);
        h.drawText(vg, "Manage presets for Elysia's config system", x + 24, y + 70, Colors.WHITE_60, 12f, Fonts.REGULAR);

        String activeName = ModuleConfigStore.INSTANCE.currentSaveTargetName();
        float statusY = y + 92f;
        h.drawRoundedRect(vg, x + CARD_X, statusY, CARD_W, 64f, cardBg(), 12f);
        h.drawRect(vg, x + CARD_X + 12f, statusY + 14f, 3f, 36f, OneConfigGui.ACCENT);
        h.drawText(vg, "ACTIVE CONFIG", x + CARD_X + 28f, statusY + 22f, OneConfigGui.ACCENT, 10f, Fonts.SEMIBOLD);
        h.drawText(vg, activeName, x + CARD_X + 28f, statusY + 46f, Colors.WHITE, 18f, Fonts.SEMIBOLD);
        h.drawText(vg, "Elysia/" + activeName, x + CARD_X + CARD_W - 24f - h.getTextWidth(vg, "Elysia/" + activeName, 12f, Fonts.REGULAR),
                statusY + 42f, Colors.WHITE_60, 12f, Fonts.REGULAR);

        float rowY = y + 172f;
        saveButton.draw(vg, x + CARD_X, rowY, inputHandler);
        newButton.draw(vg, x + CARD_X + 256f, rowY, inputHandler);
        folderButton.draw(vg, x + CARD_X + 512f, rowY, inputHandler);
        reloadButton.draw(vg, x + CARD_X + 768f, rowY, inputHandler);

        float listTitleY = y + 232f;
        if (creating) {
            nameField.draw(vg, x + CARD_X, rowY + 56f, inputHandler);
            createButton.draw(vg, x + CARD_X + 436f, rowY + 56f, inputHandler);
            cancelButton.draw(vg, x + CARD_X + 568f, rowY + 56f, inputHandler);
            listTitleY = y + 296f;
        }

        h.drawText(vg, "CONFIG FILES", x + CARD_X + 4f, listTitleY, Colors.WHITE_50, 12f, Fonts.SEMIBOLD);
        String filter = OneConfigGui.INSTANCE == null ? "" : OneConfigGui.INSTANCE.getSearchValue().toLowerCase(Locale.ROOT).trim();

        float cardY = listTitleY + 20f;
        int shown = 0;
        Runnable pendingAction = null;
        for (String name : entries) {
            if (!filter.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(filter)) continue;
            boolean isMain = MAIN_CONFIG.equals(name);
            boolean isActive = name.equalsIgnoreCase(activeName);
            float cy = cardY + shown * (CARD_H + CARD_GAP);
            boolean hovered = inputHandler.isAreaHovered(x + CARD_X, cy, CARD_W, CARD_H);

            int bg = isActive ? cardBgActive() : (hovered ? cardBgHover() : cardBg());
            h.drawRoundedRect(vg, x + CARD_X, cy, CARD_W, CARD_H, bg, 12f);
            h.drawRect(vg, x + CARD_X + 12f, cy + 14f, 3f, 36f, isActive ? OneConfigGui.ACCENT : Colors.WHITE_20);
            h.drawSvg(vg, SVGs.CONFIGS, x + CARD_X + 28f, cy + 20f, 24f, 24f,
                    isActive ? OneConfigGui.ACCENT_LIGHT : Colors.WHITE_60);
            h.drawText(vg, name, x + CARD_X + 64f, cy + 29f, Colors.WHITE, 16f, Fonts.SEMIBOLD);
            h.drawText(vg, isMain ? "Main config  -  Elysia/modules.json + hud.json"
                            : "Preset  -  Elysia/" + name,
                    x + CARD_X + 64f, cy + 48f, Colors.WHITE_60, 11f, Fonts.REGULAR);

            float badgeX = x + CARD_X + CARD_W - 116f;
            float deleteX = isActive ? badgeX - 96f : badgeX + 8f;
            boolean deleted = false;
            if (!isMain) {
                if (inputHandler.isAreaClicked(deleteX, cy + 16f, 80f, 32f)) {
                    pendingAction = () -> deletePreset(name);
                    deleted = true;
                } else {
                    boolean delHover = inputHandler.isAreaHovered(deleteX, cy + 16f, 80f, 32f);
                    h.drawRoundedRect(vg, deleteX, cy + 16f, 80f, 32f,
                            delHover ? 0x80C23333 : 0x4D8C2424, 8f);
                    h.drawText(vg, "Delete", deleteX + 22f, cy + 37f, Colors.ERROR_300, 12f, Fonts.MEDIUM);
                }
            }

            if (!deleted) {
                if (isActive) {
                    h.drawRoundedRect(vg, badgeX, cy + 20f, 80f, 24f, OneConfigGui.ACCENT_DIM, 6f);
                    h.drawText(vg, "ACTIVE", badgeX + 18f, cy + 37f, OneConfigGui.ACCENT_LIGHT, 11f, Fonts.SEMIBOLD);
                } else if (inputHandler.isAreaClicked(x + CARD_X, cy, CARD_W - (isMain ? 0f : 120f), CARD_H)) {
                    pendingAction = () -> loadConfig(name);
                } else {
                    h.drawRoundedRect(vg, badgeX, cy + 16f, 80f, 32f,
                            hovered ? OneConfigGui.ACCENT_DIM : 0x4D3B63C8, 8f);
                    h.drawText(vg, "Load", badgeX + 26f, cy + 37f, Colors.WHITE, 12f, Fonts.MEDIUM);
                }
            }
            shown++;
        }

        if (shown == 0) {
            h.drawText(vg, "No config files found.", x + CARD_X + 4f, cardY + 24f, Colors.WHITE_60, 14f, Fonts.MEDIUM);
        }
        if (pendingAction != null) pendingAction.run();
    }

    @Override
    public void keyTyped(char key, int keyCode) {
        if (!creating) return;
        if (keyCode == UKeyboard.KEY_ENTER) {
            createPreset();
            return;
        }
        if (nameField.isToggled()) nameField.keyTyped(key, keyCode);
    }

    @Override
    public int getMaxScrollHeight() {
        int base = creating ? 396 : 332;
        return Math.max(728, base + entries.size() * (int) (CARD_H + CARD_GAP) + 32);
    }

    @Override
    public boolean isBase() {
        return true;
    }

    private void refresh() {
        entries.clear();
        entries.add(MAIN_CONFIG);
        entries.addAll(ModuleConfigStore.INSTANCE.listPresetFiles());
        lastRefresh = System.currentTimeMillis();
    }

    private void saveCurrent() {
        ModuleManager.INSTANCE.save();
        String target = ModuleConfigStore.INSTANCE.currentSaveTargetName();
        notifySuccess("Saved config to " + target);
        refresh();
    }

    private void createPreset() {
        ModuleConfigStore.LoadResult result = ModuleConfigStore.INSTANCE.createPreset(nameField.getInput());
        if (result.success) {
            creating = false;
            nameField.setInput("");
            notifySuccess(result.message);
        } else {
            notifyWarn(result.message);
        }
        refresh();
    }

    private void loadConfig(String name) {
        ModuleConfigStore.LoadResult result = ModuleConfigStore.INSTANCE.loadPresetFile(name);
        if (result.success) notifySuccess(result.message);
        else notifyWarn(result.message);
        refresh();
    }

    private void deletePreset(String name) {
        if (ModuleConfigStore.INSTANCE.deletePreset(name)) {
            notifySuccess("Deleted Elysia/" + name);
        } else {
            notifyWarn("Could not delete Elysia/" + name);
        }
        refresh();
    }

    private void reloadFromDisk() {
        ModuleConfigStore.INSTANCE.reload();
        for (Module module : ModuleManager.INSTANCE.all()) {
            try {
                module.load();
            } catch (Exception e) {
                System.out.println("[Elysia] failed to reload module " + module.getName() + ": " + e);
            }
        }
        notifySuccess("Reloaded config from Elysia/");
        refresh();
    }

    private static void notifySuccess(String message) {
        NotificationManager.INSTANCE.sendSuccess("Config", message, 3500);
    }

    private static void notifyWarn(String message) {
        NotificationManager.INSTANCE.sendWarn("Config", message, 4500);
    }
}
