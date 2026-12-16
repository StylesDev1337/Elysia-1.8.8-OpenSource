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

package dev.elysia.client.nvg.font;

public class Fonts {
    public static final Font MINECRAFT_REGULAR = new Font("mc-regular", "/client/font/Minecraft-Regular.otf");

    public static final Font STTF = new Font("calibri", "/client/font/calibri.ttf");

    // ===== Open-source monospace fonts (SIL OFL) =====
    /** JetBrains Mono Regular - 主力等宽字体，数字/字母宽度一致，适合对齐 */
    public static final Font MONO = new Font("mono", "/client/font/JetBrainsMono-Regular.ttf");
    /** JetBrains Mono Bold - 等宽粗体，适合标题/强调 */
    public static final Font MONO_BOLD = new Font("mono-bold", "/client/font/JetBrainsMono-Bold.ttf");
    /** Source Code Pro Regular - 备选等宽字体 */
    public static final Font MONO_ALT = new Font("mono-alt", "/client/font/SourceCodePro-Regular.ttf");

    // ===== CJK fallback (SIL OFL) =====
    /**
     * Noto Sans SC Regular - 中文字体。
     * 上面这些拉丁/等宽字体都不含中文字形，FontHelperImpl 会把它注册成所有字体的
     * fallback：遇到中文时 NanoVG 自动切到它，中英文混排不会出现方块/空白。
     */
    public static final Font CJK = new Font("cjk", "/client/font/NotoSansSC-Regular.otf");
}
