/*
 * This file is part of OneConfig.
 * OneConfig - Next Generation Config Library for Minecraft: Java Edition
 * Copyright (C) 2021~2023 Polyfrost.
 *   <https://polyfrost.cc> <https://github.com/Polyfrost/>
 *
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 *   OneConfig is licensed under the terms of version 3 of the GNU Lesser
 * General Public License as published by the Free Software Foundation, AND
 * under the Additional Terms Applicable to OneConfig, as published by Polyfrost,
 * either version 1.0 of the Additional Terms, or (at your option) any later
 * version.
 *
 *   This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 *   You should have received a copy of the GNU Lesser General Public
 * License.  If not, see <https://www.gnu.org/licenses/>. You should
 * have also received a copy of the Additional Terms Applicable
 * to OneConfig, as published by Polyfrost. If not, see
 * <https://polyfrost.cc/legal/oneconfig/additional-terms>
 */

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
import cc.polyfrost.oneconfig.utils.color.ColorUtils;
import cc.polyfrost.oneconfig.utils.gui.GuiUtils;

import java.util.ArrayList;
import java.util.List;

import static cc.polyfrost.oneconfig.gui.elements.BasicButton.ALIGNMENT_LEFT;
import static cc.polyfrost.oneconfig.gui.elements.BasicButton.SIZE_36;

public class SideBar {
    // ★ 毛玻璃按钮调色板：半透明，透出 OneConfig 的模糊背景
    private static final ColorPalette DARK_BTN = new ColorPalette(
            0x661A1A1A, 0x802A2A2A, 0x66111111);

    private final List<BasicButton> buttons = new ArrayList<BasicButton>() {{
        int width = 192;
        add(new BasicButton(width, SIZE_36, "Introduction", SVGs.COPYRIGHT_FILL, null, ALIGNMENT_LEFT, DARK_BTN));

        add(new BasicButton(width, SIZE_36, "Combat", SVGs.COMBAT, null, ALIGNMENT_LEFT, DARK_BTN));
        add(new BasicButton(width, SIZE_36, "Misc", SVGs.MISC, null, ALIGNMENT_LEFT, DARK_BTN));
        add(new BasicButton(width, SIZE_36, "Player", SVGs.PLAYER, null, ALIGNMENT_LEFT, DARK_BTN));
        add(new BasicButton(width, SIZE_36, "Render", SVGs.RENDER, null, ALIGNMENT_LEFT, DARK_BTN));

        add(new BasicButton(width, SIZE_36, "Preferences", SVGs.SETTINGS_02, null, ALIGNMENT_LEFT, DARK_BTN));
        add(new BasicButton(width, SIZE_36, "Configs", SVGs.CONFIGS, null, ALIGNMENT_LEFT, DARK_BTN));
    }};

    private final BasicButton loginButton = new BasicButton(192, SIZE_36, "Login", SVGs.LOGIN, null, ALIGNMENT_LEFT, DARK_BTN);
    private final BasicButton hudButton = new BasicButton(192, SIZE_36, "Edit HUD", SVGs.LAYOUT_ALT, null, ALIGNMENT_LEFT, DARK_BTN);
    private final BasicButton closeButton = new BasicButton(192, SIZE_36, "Close", SVGs.X_CLOSE, null, ALIGNMENT_LEFT, ColorPalette.TERTIARY_DESTRUCTIVE);

    private int selected = 1;
    private Animation moveAnimation = null;
    private Animation sizeAnimation = null;
    private int y;
    private int sidebarY;

    public SideBar() {
        buttons.get(0).setClickAction(new CreditsPage());
        for (int i = 1; i <= 4; i++) {
            int finalI = i;
            buttons.get(i).setClickAction(new ModsPage(finalI));
        }
        buttons.get(5).setClickAction(new ModConfigPage(Preferences.getInstance().mod.defaultPage, true));
        buttons.get(6).setClickAction(new ConfigsPage());
        hudButton.setClickAction(() -> GuiUtils.displayScreen(new HudGui()));
        closeButton.setClickAction(GuiUtils::closeScreen);
        for (BasicButton button : buttons) {
            if (button.hasClickAction()) continue;
            button.disable(true);
        }
    }

    public void draw(long vg, int x, int y, InputHandler inputHandler) {
        final NanoVGHelper nanoVGHelper = NanoVGHelper.INSTANCE;

        this.y = y;
        for (BasicButton button : buttons) {
            if (!button.isClicked()) continue;
            moveSideBar(button, false);
            break;
        }
        if (moveAnimation != null) {
            nanoVGHelper.drawRoundedRect(vg, x + 16, y + moveAnimation.get() - (sizeAnimation.get() - 36) / 2f,
                    192, sizeAnimation.get(0), ColorUtils.setAlpha(Colors.PRIMARY_600, 140), 12);
            if (moveAnimation.isFinished() && sizeAnimation.isFinished()) {
                moveAnimation = null;
                sizeAnimation = null;
                buttons.get(selected).setColorPalette(ColorPalette.PRIMARY);
            }
        }

        // 原版排版：calcAndIncrementLn 那套恢复
        sidebarY = y + 44;
        buttons.get(0).draw(vg, x + 16, calcAndIncrementLn(sidebarY), inputHandler);
        nanoVGHelper.drawText(vg, "Modules", x + 16, calcAndIncrementLn(sidebarY + 26), Colors.WHITE_50, 12, Fonts.SEMIBOLD);
        sidebarY = sidebarY - 26;
        buttons.get(1).draw(vg, x + 16, calcAndIncrementLn(sidebarY), inputHandler);
        buttons.get(2).draw(vg, x + 16, calcAndIncrementLn(sidebarY), inputHandler);
        buttons.get(3).draw(vg, x + 16, calcAndIncrementLn(sidebarY), inputHandler);
        buttons.get(4).draw(vg, x + 16, calcAndIncrementLn(sidebarY), inputHandler);
        nanoVGHelper.drawText(vg, "Personalization", x + 16, calcAndIncrementLn(sidebarY + 26), Colors.WHITE_50, 12, Fonts.SEMIBOLD);
        sidebarY = sidebarY - 26;
        buttons.get(5).draw(vg, x + 16, calcAndIncrementLn(sidebarY), inputHandler);
        buttons.get(6).draw(vg, x + 16, calcAndIncrementLn(sidebarY), inputHandler);
        sidebarY = 0;

        loginButton.draw(vg, x + 16, y + 660, inputHandler);
        hudButton.draw(vg, x + 16, y + 704, inputHandler);
        closeButton.draw(vg, x + 16, y + 748, inputHandler);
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

    // Utils
    private int calcAndIncrementLn(int n) {
        sidebarY = n + 36;
        return sidebarY;
    }
}