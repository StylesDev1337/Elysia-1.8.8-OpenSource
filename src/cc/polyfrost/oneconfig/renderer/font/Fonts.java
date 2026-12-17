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

package cc.polyfrost.oneconfig.renderer.font;

public class Fonts {
    public static final Font BOLD = new Font("inter-bold", "/assets/oneconfig/font/Bold.ttf");
    public static final Font SEMIBOLD = new Font("inter-semibold", "/assets/oneconfig/font/SemiBold.ttf");
    public static final Font MEDIUM = new Font("inter-medium", "/assets/oneconfig/font/Medium.ttf");
    public static final Font REGULAR = new Font("inter-regular", "/assets/oneconfig/font/Regular.ttf");
    public static final Font MINECRAFT_REGULAR = new Font("mc-regular", "/client/font/Minecraft-Regular.otf");
    public static final Font MINECRAFT_BOLD = new Font("mc-bold", "/assets/oneconfig/font/Minecraft-Bold.otf");

    // === OneConfig (Hazel port): point to real HarmonyOS Sans files in assets/hazel/font/
    // (原 southside 路径在本项目不存在，导致字体加载失败回退 Inter)
    public static final Font WQY = new Font("wqy", "/assets/hazel/font/Regular.ttf");
    public static final Font HMOS = new Font("hmos", "/assets/hazel/font/Regular.ttf");
    public static final Font HMOS_SEMIBOLD = new Font("hmos-semibold", "/assets/hazel/font/SemiBold.ttf");

    // === Elysia 客户端字体（原先散落在 dev.elysia.client.nvg.font.Fonts，现统一到这里） ===
    /** 兜底字体：资源缺失时其他字体会被别名到它。 */
    public static final Font STTF = new Font("calibri", "/client/font/calibri.ttf");
    /** JetBrains Mono Regular - 主力等宽字体，适合数字/字母对齐 */
    public static final Font MONO = new Font("mono", "/client/font/JetBrainsMono-Regular.ttf");
    /** JetBrains Mono Bold - 等宽粗体，适合标题/强调 */
    public static final Font MONO_BOLD = new Font("mono-bold", "/client/font/JetBrainsMono-Bold.ttf");
    /** Source Code Pro Regular - 备选等宽字体 */
    public static final Font MONO_ALT = new Font("mono-alt", "/client/font/SourceCodePro-Regular.ttf");
    /** Noto Sans SC Regular - 中文字体；FontHelperImpl 会把它挂成所有字体的 fallback。 */
    public static final Font CJK = new Font("cjk", "/client/font/NotoSansSC-Regular.otf");
}
