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
            // Missing/broken font file: alias the font's name to Inter Regular so text
            // still renders (CJK will show as boxes until the real font file is added),
            // instead of killing every NanoVG frame with an exception.
            try {
                ByteBuffer fallback = IOUtils.resourceToByteBuffer(Fonts.REGULAR.getFileName(), Font.class);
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
