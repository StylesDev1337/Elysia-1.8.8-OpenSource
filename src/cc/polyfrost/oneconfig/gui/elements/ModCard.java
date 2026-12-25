/*
 * This file is part of OneConfig.
 * OneConfig - Next Generation Config Library for Minecraft: Java Edition
 * Copyright (C) 2021~2023 Polyfrost and Kendell R.
 *   <https://polyfrost.cc> <https://github.com/Polyfrost/>
 * Co-author: Kendell R (KTibow) <https://github.com/KTibow>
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

package cc.polyfrost.oneconfig.gui.elements;

import cc.polyfrost.oneconfig.config.data.Mod;
import cc.polyfrost.oneconfig.gui.OneConfigGui;
import cc.polyfrost.oneconfig.gui.animations.ColorAnimation;
import cc.polyfrost.oneconfig.gui.pages.ModConfigPage;
import cc.polyfrost.oneconfig.gui.pages.ModsPage;
import cc.polyfrost.oneconfig.internal.assets.Colors;
import cc.polyfrost.oneconfig.internal.assets.SVGs;
import cc.polyfrost.oneconfig.internal.config.OneConfigConfig;
import cc.polyfrost.oneconfig.internal.config.compatibility.forge.ForgeCompat;
import cc.polyfrost.oneconfig.internal.config.core.ConfigCore;
import cc.polyfrost.oneconfig.platform.Platform;
import cc.polyfrost.oneconfig.renderer.NanoVGHelper;
import cc.polyfrost.oneconfig.renderer.font.Fonts;
import cc.polyfrost.oneconfig.renderer.scissor.Scissor;
import cc.polyfrost.oneconfig.renderer.scissor.ScissorHelper;
import cc.polyfrost.oneconfig.utils.InputHandler;
import cc.polyfrost.oneconfig.utils.color.ColorPalette;
import cc.polyfrost.oneconfig.utils.color.ColorUtils;
import org.jetbrains.annotations.NotNull;

public class ModCard extends BasicElement {
    private final Mod modData;
    private final BasicButton favoriteButton = new BasicButton(32, 32, SVGs.HEART_OUTLINE, BasicButton.ALIGNMENT_CENTER, ColorPalette.TERTIARY);
    private final ColorAnimation colorFrame = new ColorAnimation(ColorPalette.SECONDARY);
    private final ColorAnimation colorToggle;
    private boolean active, disabled, favorite;
    private boolean isHoveredMain = false;
    private final ModsPage page;

    public ModCard(@NotNull Mod mod, boolean active, boolean disabled, boolean favorite, ModsPage page) {
        super(244, 119, false);
        this.modData = mod;
        this.active = active;
        toggled = active;
        colorToggle = new ColorAnimation(active ? ColorPalette.PRIMARY : ColorPalette.SECONDARY);
        this.disabled = disabled;
        this.favorite = favorite;
        favoriteButton.setToggled(favorite);
        toggled = active;
        this.page = page;
    }

    @Override
    public void draw(long vg, float x, float y, InputHandler inputHandler) {
        super.update(x, y, inputHandler);
        ScissorHelper scissorHelper = ScissorHelper.INSTANCE;
        NanoVGHelper nanoVGHelper = NanoVGHelper.INSTANCE;

        String cleanName = modData.name.replaceAll("§.", "");
        Scissor scissor = scissorHelper.scissor(vg, x, y, width, height);

        isHoveredMain = inputHandler.isAreaHovered(x, y, width, 87);
        boolean isHoveredSecondary = inputHandler.isAreaHovered(x, y + 87, width - 32, 32) && !disabled;
        if (disabled) nanoVGHelper.setAlpha(vg, 0.5f);

        // ★ 毛玻璃卡片背景：降 alpha，透出 OneConfig 的模糊背景
        int frameColor = boostAlpha(
                colorFrame.getColor(isHoveredMain, isHoveredMain && Platform.getMousePlatform().isButtonDown(0)),
                0.55f);
        nanoVGHelper.drawRoundedRectVaried(vg, x, y, width, 87, frameColor, 12f, 12f, 0f, 0f);

        // ★ 下半部开关条：同样半透明
        int toggleColor = boostAlpha(
                colorToggle.getColor(isHoveredSecondary, isHoveredSecondary && Platform.getMousePlatform().isButtonDown(0)),
                0.62f);
        nanoVGHelper.drawRoundedRectVaried(vg, x, y + 87, width, 32, toggleColor, 0f, 0f, 12f, 12f);

        // 现代描边：整卡细描边，hover 时染上强调色
        nanoVGHelper.drawHollowRoundRect(vg, x, y, width, height,
                isHoveredMain ? OneConfigGui.ACCENT_DIM : OneConfigGui.STROKE, 12f, 1f);
        nanoVGHelper.drawLine(vg, x, y + 86, x + width, y + 86, 2, OneConfigGui.STROKE);
        if (active && !disabled) {
            // 激活模块：左侧强调色竖条
            nanoVGHelper.drawRoundedRect(vg, x + 2, y + 12, 3f, 63f, OneConfigGui.ACCENT, 2f);
        }

        drawIcon(nanoVGHelper, vg, x, y, cleanName);

        favoriteButton.draw(vg, x + 212, y + 87, inputHandler);
        favorite = favoriteButton.isToggled();
        if (favoriteButton.isClicked()) {
            if (favorite) OneConfigConfig.favoriteMods.add(modData.name);
            else OneConfigConfig.favoriteMods.remove(modData.name);
            ConfigCore.sortMods();
            page.reloadMods();
            // ★ reloadMods 可能销毁当前卡片，立刻 return
            scissorHelper.resetScissor(vg, scissor);
            nanoVGHelper.setAlpha(vg, 1f);
            return;
        }
        Scissor scissor2 = scissorHelper.scissor(vg, x, y + 87, width - 32, 32);
        nanoVGHelper.drawText(vg, cleanName, x + 12, y + 103,
                ColorUtils.setAlpha(Colors.WHITE, (int) (colorToggle.getAlpha() * 255)),
                14f, Fonts.MEDIUM);
        scissorHelper.resetScissor(vg, scissor2);
        if (favorite) favoriteButton.setLeftIcon(SVGs.HEART_FILL);
        else favoriteButton.setLeftIcon(SVGs.HEART_OUTLINE);

        if (clicked && isHoveredMain) {
            if (!active) toggled = false;
        }
        if (clicked && favoriteButton.hovered) toggled = false;
        if (clicked && !isHoveredSecondary && active) toggled = true;
        // ★ 用 && 而不是 &，语义更清晰
        if (!active && disabled) toggled = false;

        if (active != toggled) {
            active = toggled;
            // ★ modData.config 可能为 null，防御性判断
            if (modData != null && modData.config != null && modData.config.canToggle) {
                colorToggle.setPalette(active ? ColorPalette.PRIMARY : ColorPalette.SECONDARY);
                modData.config.setEnable(active);
                modData.config.save();
            } else {
                toggled = active = true;
            }
        }
        nanoVGHelper.setAlpha(vg, 1f);
        scissorHelper.resetScissor(vg, scissor);
    }

    /**
     * 缩放颜色 alpha（钳制到 255）。只改 alpha，RGB 不动。
     * factor > 1 让颜色更实，factor < 1 让颜色更透（毛玻璃）。
     */
    private static int boostAlpha(int color, float factor) {
        int a = Math.min(255, Math.round(((color >>> 24) & 0xFF) * factor));
        return (a << 24) | (color & 0xFFFFFF);
    }

    protected void drawIcon(NanoVGHelper nanoVGHelper, long vg, float x, float y, String cleanName) {
        int width = modData.iconWidth == -1 ? 56 : modData.iconWidth;
        int height = modData.iconHeight == -1 ? width : modData.iconHeight;
        float cx = x + 122f;
        float cy = y + 43f;

        if (modData.modIcon != null) {
            // 图标底衬：柔和的深色圆角板 + 细描边，让图标更有层次
            float plate = Math.max(width, height) + 16f;
            nanoVGHelper.drawRoundedRect(vg, cx - plate / 2f, cy - plate / 2f, plate, plate,
                    cc.polyfrost.oneconfig.internal.assets.Theme.isBright() ? 0x33D0D5DE : 0x3310161C, 16f);
            nanoVGHelper.drawHollowRoundRect(vg, cx - plate / 2f, cy - plate / 2f, plate, plate,
                    active ? OneConfigGui.ACCENT_DIM : OneConfigGui.STROKE, 16f, 1f);
            if (modData.modIcon.toLowerCase().endsWith(".svg")) {
                nanoVGHelper.drawSvg(vg, modData.modIcon, cx - width / 2f, cy - height / 2f, width, height);
            } else {
                nanoVGHelper.drawRoundImage(vg, modData.modIcon, cx - width / 2f, cy - height / 2f, width, height, 12f);
            }
        } else {
            nanoVGHelper.drawText(vg, cleanName,
                    x + Math.max(0, (244 - nanoVGHelper.getTextWidth(vg, cleanName, 16, Fonts.SPACE_GROTESK_BOLD))) / 2f,
                    y + 44,
                    ColorUtils.setAlpha(Colors.WHITE, (int) (colorFrame.getAlpha() * 255)),
                    16, Fonts.SPACE_GROTESK_BOLD);
        }
    }

    public void onClick() {
        if (isHoveredMain) {
            if (modData instanceof ForgeCompat.ForgeCompatMod) {
                Runnable runnable = ForgeCompat.compatMods.get(modData);
                if (runnable != null) {
                    runnable.run();
                    return;
                }
            }
            OneConfigGui.INSTANCE.openPage(new ModConfigPage(modData.defaultPage));
        }
    }

    public Mod getModData() {
        return modData;
    }

    public boolean isDisabled() {
        return disabled;
    }

    public void setDisabled(boolean disabled) {
        this.disabled = disabled;
    }

    public boolean isActive() {
        return active;
    }

    public boolean isFavorite() {
        return favorite;
    }
}