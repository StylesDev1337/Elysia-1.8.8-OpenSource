package cc.polyfrost.oneconfig.gui;

import cc.polyfrost.oneconfig.gui.animations.Animation;
import cc.polyfrost.oneconfig.gui.animations.DummyAnimation;
import cc.polyfrost.oneconfig.gui.animations.EaseOutExpo;
import cc.polyfrost.oneconfig.gui.elements.BasicButton;
import cc.polyfrost.oneconfig.gui.pages.ConfigsPage;
import cc.polyfrost.oneconfig.gui.pages.CreditsPage;
import cc.polyfrost.oneconfig.gui.pages.ModConfigPage;
import cc.polyfrost.oneconfig.gui.pages.ModsPage;
import cc.polyfrost.oneconfig.internal.assets.Colors;
import cc.polyfrost.oneconfig.internal.assets.SVGs;
import cc.polyfrost.oneconfig.internal.config.Preferences;
import cc.polyfrost.oneconfig.internal.gui.HudGui;
import cc.polyfrost.oneconfig.renderer.NanoVGHelper;
import cc.polyfrost.oneconfig.renderer.font.Fonts;
import cc.polyfrost.oneconfig.utils.InputHandler;
import cc.polyfrost.oneconfig.utils.color.ColorPalette;
import cc.polyfrost.oneconfig.utils.gui.GuiUtils;
import dev.elysia.client.module.Category;

import java.util.ArrayList;
import java.util.List;

import static cc.polyfrost.oneconfig.gui.elements.BasicButton.ALIGNMENT_LEFT;
import static cc.polyfrost.oneconfig.gui.elements.BasicButton.SIZE_36;

public class SideBar {
    private static ColorPalette DARK_BTN = new ColorPalette(
            0x661A1A1A, 0x802A2A2A, 0x66111111);

    /** Rebuilds sidebar button palette in place for the active theme. */
    static void applyTheme() {
        if (cc.polyfrost.oneconfig.internal.assets.Theme.isBright()) {
            DARK_BTN.set(0x66E8EBF0, 0x80D5DAE2, 0x66F2F4F7);
        } else {
            DARK_BTN.set(0x661A1A1A, 0x802A2A2A, 0x66111111);
        }
    }

    private final List<BasicButton> buttons = new ArrayList<BasicButton>() {{
        int width = 192;
        add(new BasicButton(width, SIZE_36, "Credits", SVGs.COPYRIGHT_FILL, null, ALIGNMENT_LEFT, DARK_BTN));
        add(new BasicButton(width, SIZE_36, "Combat", SVGs.COMBAT, null, ALIGNMENT_LEFT, DARK_BTN));
        add(new BasicButton(width, SIZE_36, "Movement", SVGs.MISC, null, ALIGNMENT_LEFT, DARK_BTN));
        add(new BasicButton(width, SIZE_36, "Player", SVGs.PLAYER, null, ALIGNMENT_LEFT, DARK_BTN));
        add(new BasicButton(width, SIZE_36, "Render", SVGs.RENDER, null, ALIGNMENT_LEFT, DARK_BTN));
        add(new BasicButton(width, SIZE_36, "Preferences", SVGs.SETTINGS_02, null, ALIGNMENT_LEFT, DARK_BTN));
        add(new BasicButton(width, SIZE_36, "Configs", SVGs.CONFIGS, null, ALIGNMENT_LEFT, DARK_BTN));
    }};

    private final BasicButton hudButton = new BasicButton(192, SIZE_36, "Edit HUD", SVGs.LAYOUT_ALT, null, ALIGNMENT_LEFT, DARK_BTN);
    private final BasicButton closeButton = new BasicButton(192, SIZE_36, "Close", SVGs.X_CLOSE, null, ALIGNMENT_LEFT, ColorPalette.TERTIARY_DESTRUCTIVE);

    private int selected = 1;
    private Animation moveAnimation = null;
    private Animation sizeAnimation = null;
    private int y;
    private int sidebarY;

    public SideBar() {
        buttons.get(0).setClickAction(new CreditsPage());
        buttons.get(1).setClickAction(new ModsPage(Category.COMBAT));
        buttons.get(2).setClickAction(new ModsPage(Category.MOVEMENT));
        buttons.get(3).setClickAction(new ModsPage(Category.PLAYER));
        buttons.get(4).setClickAction(new ModsPage(Category.RENDER));
        buttons.get(5).setClickAction(new ModConfigPage(Preferences.getInstance().mod.defaultPage, true));
        buttons.get(6).setClickAction(new ConfigsPage());
        hudButton.setClickAction(() -> GuiUtils.displayScreen(new HudGui()));
        closeButton.setClickAction(GuiUtils::closeScreen);
        for (BasicButton button : buttons) {
            button.setNoBackground(true);
            if (button.hasClickAction()) continue;
            button.disable(true);
        }
        hudButton.setNoBackground(true);
        closeButton.setNoBackground(true);
    }

    public void draw(long vg, int x, int y, InputHandler inputHandler) {
        final NanoVGHelper nanoVGHelper = NanoVGHelper.INSTANCE;

        this.y = y;
        for (BasicButton button : buttons) {
            if (!button.isClicked()) continue;
            moveSideBar(button, false);
            break;
        }
        float indY = -1f;
        if (moveAnimation != null) {
            indY = y + moveAnimation.get() - (sizeAnimation.get() - 36) / 2f;
            if (moveAnimation.isFinished() && sizeAnimation.isFinished()) {
                moveAnimation = null;
                sizeAnimation = null;
            }
        }

        sidebarY = y + 44;
        buttons.get(0).draw(vg, x + 16, calcAndIncrementLn(sidebarY), inputHandler);
        drawSection(vg, nanoVGHelper, x + 16, calcAndIncrementLn(sidebarY + 26) - 2, "MODULES");
        sidebarY = sidebarY - 26;
        buttons.get(1).draw(vg, x + 16, calcAndIncrementLn(sidebarY), inputHandler);
        buttons.get(2).draw(vg, x + 16, calcAndIncrementLn(sidebarY), inputHandler);
        buttons.get(3).draw(vg, x + 16, calcAndIncrementLn(sidebarY), inputHandler);
        buttons.get(4).draw(vg, x + 16, calcAndIncrementLn(sidebarY), inputHandler);
        drawSection(vg, nanoVGHelper, x + 16, calcAndIncrementLn(sidebarY + 26) - 2, "PERSONALIZATION");
        sidebarY = sidebarY - 26;
        buttons.get(5).draw(vg, x + 16, calcAndIncrementLn(sidebarY), inputHandler);
        buttons.get(6).draw(vg, x + 16, calcAndIncrementLn(sidebarY), inputHandler);
        sidebarY = 0;

        nanoVGHelper.drawLine(vg, x + 20, y + 648, x + 204, y + 648, 1, OneConfigGui.STROKE);
        hudButton.draw(vg, x + 16, y + 660, inputHandler);
        closeButton.draw(vg, x + 16, y + 704, inputHandler);

        if (indY < 0f) indY = buttons.get(selected).y;
        nanoVGHelper.drawRect(vg, x + 16, indY + 8, 3, 20, OneConfigGui.ACCENT);
    }

    private static void drawSection(long vg, NanoVGHelper h, float x, float y, String label) {
        h.drawRoundedRect(vg, x, y + 9, 3f, 12f, OneConfigGui.ACCENT, 2f);
        h.drawText(vg, label, x + 11, y + 12, Colors.WHITE_50, 12, Fonts.SEMIBOLD);
    }

    public void pageOpened(String page) {
        pageOpened(page, false);
    }

    public void pageOpened(String page, boolean instant) {
        for (BasicButton button : buttons) {
            if (!button.getText().equalsIgnoreCase(page)) continue;
            moveSideBar(button, instant);
            return;
        }
    }

    private void moveSideBar(BasicButton button, boolean instant) {
        if (button.equals(buttons.get(selected))) return;
        buttons.get(selected).setColorPalette(DARK_BTN);
        if (instant) {
            moveAnimation = new DummyAnimation(button.y - y);
        } else {
            moveAnimation = new EaseOutExpo(300, buttons.get(selected).y - y, button.y - y, false);
        }
        sizeAnimation = new DummyAnimation(36);
        selected = buttons.indexOf(button);
    }

    private int calcAndIncrementLn(int n) {
        sidebarY = n + 36;
        return sidebarY;
    }
}