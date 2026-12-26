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
 *   You should have received a copy of the GNU Lesser General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>. You should
 * have also received a copy of the Additional Terms Applicable
 * to OneConfig, as published by Polyfrost. If not, see
 * <https://polyfrost.cc/legal/oneconfig/additional-terms>
 */

package dev.elysia.client.nvg.font;

/**
 * 全客户端字体表（精简后只保留 4 个字体文件）。
 *
 * <ul>
 *   <li>{@link #SPACE_GROTESK_MEDIUM} —— CustomMainMenu / HUD 正文（常规）</li>
 *   <li>{@link #SPACE_GROTESK_BOLD}   —— 粗体（标题 / 水印 / 强调）</li>
 *   <li>{@link #MONO}                 —— NameTag 专用等宽（JetBrains Mono Regular）</li>
 *   <li>{@link #CJK}                  —— 中文及全局 fallback（Noto Sans SC）</li>
 * </ul>
 *
 * <p>OnConfig 框架 GUI 自身仍使用 {@code assets/oneconfig/font} 下的 HarmonyOS Sans 四档
 * （BOLD/SEMIBOLD/MEDIUM/REGULAR），这 4 个常量只给 OneConfig 界面用，客户端代码请用
 * Space Grotesk 或 {@code RenderUtil.FONT_*}。
 */
public class Fonts {
    // === OneConfig GUI 专用（assets/oneconfig/font，框架设置界面渲染用，勿删） ===
    public static final Font BOLD = new Font("inter-bold", "/assets/oneconfig/font/Bold.ttf");
    public static final Font SEMIBOLD = new Font("inter-semibold", "/assets/oneconfig/font/SemiBold.ttf");
    public static final Font MEDIUM = new Font("inter-medium", "/assets/oneconfig/font/Medium.ttf");
    public static final Font REGULAR = new Font("inter-regular", "/assets/oneconfig/font/Regular.ttf");

    // === 客户端字体（resources/client/font/，仅 4 个文件） ===

    /** 中文及全局 fallback：Noto Sans SC Regular；FontHelperImpl 会把它挂到所有字体上。 */
    public static final Font CJK = new Font("cjk", "/client/font/NotoSansSC-Regular.otf");

    /** NameTag 专用等宽：JetBrains Mono Regular。 */
    public static final Font MONO = new Font("mono", "/client/font/JetBrainsMono-Regular.ttf");

    /** 常规字重：Space Grotesk Medium（CustomMainMenu / HUD 正文 / 数值）。 */
    public static final Font SPACE_GROTESK_MEDIUM = new Font("space-grotesk-medium", "/client/font/SpaceGrotesk-Medium.ttf");

    /** 粗体：Space Grotesk Bold（水印 / 卡片标题 / 强调）。 */
    public static final Font SPACE_GROTESK_BOLD = new Font("space-grotesk-bold", "/client/font/SpaceGrotesk-Bold.ttf");
}
