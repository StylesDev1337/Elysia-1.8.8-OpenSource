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

package cc.polyfrost.oneconfig.internal.renderer;

import cc.polyfrost.oneconfig.renderer.font.Font;
import cc.polyfrost.oneconfig.renderer.font.FontHelper;
import cc.polyfrost.oneconfig.renderer.font.Fonts;
import cc.polyfrost.oneconfig.utils.IOUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;

import static org.lwjgl.nanovg.NanoVG.nvgCreateFontMem;

public class FontHelperImpl implements FontHelper {

    private static final Logger LOGGER = LogManager.getLogger("OneConfig/Fonts");

    /**
     * Load all fonts in the Fonts class
     *
     * @param vg NanoVG context
     */

    public void initialize(long vg) {
        for (Field field : Fonts.class.getDeclaredFields()) {
            try {
                field.setAccessible(true);
                Object font = field.get(null);
                if (!(font instanceof Font)) continue;
                loadFont(vg, (Font) font);
            } catch (Exception e) {
                // a single broken font must never take down the whole NanoVG renderer
                LOGGER.error("Failed to initialize a font", e);
            }
        }
        registerCjkFallbacks(vg);
    }

    /**
     * 给所有字体挂上中文回退字体（{@link Fonts#CJK}）。
     *
     * <p>项目里保留的拉丁字体（Space Grotesk / JetBrains Mono）只有拉丁字形，
     * 直接画中文会变成空白或方块。这里对每个已注册字体调用
     * {@code nvgAddFallbackFontId(base, cjk)}，之后用原字体画中文时 NanoVG 会自动从
     * CJK 字体里取对应字形，文本测量（nvgTextBounds）也会把回退字形的宽度算进去。
     * 每个 NanoVG 上下文都要单独注册一次，所以在 initialize 里（而不是 loadFont）做。
     */
    private void registerCjkFallbacks(long vg) {
        try {
            int cjkId = org.lwjgl.nanovg.NanoVG.nvgFindFont(vg, Fonts.CJK.getName());
            if (cjkId == -1) {
                LOGGER.warn("CJK fallback font '{}' is not loaded", Fonts.CJK.getName());
                return;
            }
            for (Field field : Fonts.class.getDeclaredFields()) {
                try {
                    field.setAccessible(true);
                    Object value = field.get(null);
                    if (!(value instanceof Font)) continue;
                    Font font = (Font) value;
                    if (font == Fonts.CJK) continue;
                    int fontId = org.lwjgl.nanovg.NanoVG.nvgFindFont(vg, font.getName());
                    if (fontId != -1) {
                        org.lwjgl.nanovg.NanoVG.nvgAddFallbackFontId(vg, fontId, cjkId);
                    }
                } catch (Throwable t) {
                    LOGGER.error("Failed to attach CJK fallback for a font", t);
                }
            }
        } catch (Throwable t) {
            // fallback API 不可用时不让整体崩溃（最坏情况：中文不显示）
            LOGGER.error("Failed to register CJK fallback fonts", t);
        }
    }

    /**
     * Load a font into NanoVG
     *
     * @param vg   NanoVG context
     * @param font The font to be loaded
     */
    public void loadFont(long vg, Font font) {
        // === OneConfig (Hazel port) ===
        // Hazel 有两个 NanoVG 上下文（NanoVGQueue 的 vg 和 OneConfig 自己的 vg），
        // 同一个 Font 必须能注册到每个上下文。isLoaded() 只能做一次性判断，
        // 会导致第二个上下文里没有任何字体（文字全部消失），所以改成按上下文查重。
        if (org.lwjgl.nanovg.NanoVG.nvgFindFont(vg, font.getName()) != -1) return;

        int loaded = -1;
        try {
            ByteBuffer buffer = font.getBuffer();
            if (buffer == null) {
                buffer = IOUtils.resourceToByteBuffer(font.getFileName(), font.getClass());
                font.setBuffer(buffer);
            }
            // freeData=0：buffer 由 Font 持有（可能注册到多个上下文），不要让 NanoVG 释放
            loaded = nvgCreateFontMem(vg, font.getName(), buffer, 0);
        } catch (IOException e) {
            loaded = -1;
        }

        if (loaded == -1) {
            // Missing/broken font file: alias that font's name to the always-bundled
            // fallback font (Fonts.SPACE_GROTESK_MEDIUM) so every font name still resolves
            // and text renders instead of silently disappearing. CJK glyphs come from
            // the fallback registered in registerCjkFallbacks().
            try {
                ByteBuffer fallback = IOUtils.resourceToByteBuffer(Fonts.SPACE_GROTESK_MEDIUM.getFileName(), Font.class);
                loaded = nvgCreateFontMem(vg, font.getName(), fallback, 0);
                font.setBuffer(fallback);
                LOGGER.warn("Font '{}' ({}) could not be loaded, falling back to the default font",
                        font.getName(), font.getFileName());
            } catch (IOException e) {
                LOGGER.error("Failed to load the fallback font for '{}'", font.getName(), e);
            }
        }

        // mark as loaded either way so it is not retried every frame
        font.setLoaded(true);
    }
}
