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

package cc.polyfrost.oneconfig.utils.color;


import cc.polyfrost.oneconfig.internal.assets.Colors;
import cc.polyfrost.oneconfig.config.core.OneColor;

import java.awt.*;

import static cc.polyfrost.oneconfig.internal.assets.Colors.*;

public class ColorPalette {
    /**
     * Bumped whenever theme palettes are rebuilt so {@link cc.polyfrost.oneconfig.gui.animations.ColorAnimation}
     * re-reads colors even when hover/press state is unchanged.
     */
    public static volatile int themeVersion = 0;

    /**
     * Always returns transparent.
     */
    public static final ColorPalette TRANSPARENT = new ColorPalette("Transparent", Colors.TRANSPARENT, Colors.TRANSPARENT, Colors.TRANSPARENT);
    /**
     * <h1>Primary Color Scheme</h1> Normal: Primary 600,<br> Hover: Primary 700,<br> Clicked: Primary 700 (80%)
     */
    public static final ColorPalette PRIMARY = new ColorPalette("Primary", PRIMARY_600, PRIMARY_700, PRIMARY_700_80);
    /**
     * <h1>Secondary Color Scheme</h1> Normal: Gray 500,<br> Hover: Gray 400,<br> Clicked: Gray 400 (80%)
     */
    public static final ColorPalette SECONDARY = new ColorPalette("Secondary", Colors.GRAY_500, Colors.GRAY_400, Colors.GRAY_400_80);
    /**
     * <h1>Tertiary Color Scheme</h1> Normal: Transparent (Text=White 90%),<br> Hover: Transparent (Text=White 100%),<br> Clicked: Transparent (Text=White 80%)
     * <h2>NOTICE this returns the text colors as it is always transparent.</h2>
     */
    public static final ColorPalette TERTIARY = new ColorPalette("Tertiary", WHITE_80, WHITE, WHITE_80);
    /**
     * <h1>Primary Destructive Color Scheme</h1> Normal: Error 700,<br> Hover: Error 600,<br> Clicked: Error 600 (80%)
     */
    public static final ColorPalette PRIMARY_DESTRUCTIVE = new ColorPalette("Primary Destructive", ERROR_700, ERROR_600, ERROR_600_80);
    /**
     * <h1>Secondary Destructive Color Scheme</h1> Normal: Gray 500,<br> Hover: Error 800,<br> Clicked: Error 800 (80%)
     */
    public static final ColorPalette SECONDARY_DESTRUCTIVE = new ColorPalette("Secondary Destructive", Colors.GRAY_500, ERROR_800, ERROR_800_80);
    /**
     * <h1>Tertiary Destructive Color Scheme</h1> Normal: Transparent (Text=White 90%),<br> Hover: Transparent (Text=Error 300),<br> Clicked: Transparent (Text=Error 300 80%)
     * <h2>NOTICE this returns the text colors as it is always transparent.</h2>
     */
    public static final ColorPalette TERTIARY_DESTRUCTIVE = new ColorPalette("Tertiary Destructive", WHITE_90, ERROR_600_80, ERROR_600_80);

    /**
     * Rebuilds shared static palettes in place from current {@link Colors} values so existing
     * {@link cc.polyfrost.oneconfig.gui.animations.ColorAnimation} references pick up the new theme.
     */
    public static void applyTheme() {
        PRIMARY.set(PRIMARY_600, PRIMARY_700, PRIMARY_700_80);
        SECONDARY.set(Colors.GRAY_500, Colors.GRAY_400, Colors.GRAY_400_80);
        TERTIARY.set(WHITE_80, WHITE, WHITE_80);
        PRIMARY_DESTRUCTIVE.set(ERROR_700, ERROR_600, ERROR_600_80);
        SECONDARY_DESTRUCTIVE.set(Colors.GRAY_500, ERROR_800, ERROR_800_80);
        TERTIARY_DESTRUCTIVE.set(WHITE_90, ERROR_600_80, ERROR_600_80);
        themeVersion++;
    }

    private final String name;
    private int colorNormal;
    private int colorHovered;
    private int colorPressed;
    private float[] colorNormalf;
    private float[] colorHoveredf;
    private float[] colorPressedf;

    /**
     * <h1>Create a new ColorPalette.</h1>
     * This color palette is used with animations, and the elements like BasicButton, BasicElement, and more.
     * <br> This method takes integers in ARGB format, like many other classes, such as {@link OneColor} and {@link Color}.
     *
     * @param colorNormal  the color of the element when it is not hovered or pressed.
     * @param colorHovered the color of the element when it is hovered.
     * @param colorPressed the color of the element when it is pressed.
     */
    public ColorPalette(int colorNormal, int colorHovered, int colorPressed) {
        this("Unnamed", colorNormal, colorHovered, colorPressed);
    }

    /**
     * <h1>Create a new ColorPalette.</h1>
     * This color palette is used with animations, and the elements like BasicButton, BasicElement, and more.
     * <br> This method takes integers in ARGB format, like many other classes, such as {@link OneColor} and {@link Color}.
     *
     * @param name         the name of the color palette.
     * @param colorNormal  the color of the element when it is not hovered or pressed.
     * @param colorHovered the color of the element when it is hovered.
     * @param colorPressed the color of the element when it is pressed.
     */
    public ColorPalette(String name, int colorNormal, int colorHovered, int colorPressed) {
        this.name = name;
        this.colorNormal = colorNormal;
        this.colorHovered = colorHovered;
        this.colorPressed = colorPressed;
        this.colorNormalf = new float[]{ColorUtils.getRed(colorNormal) / 255f, ColorUtils.getGreen(colorNormal) / 255f, ColorUtils.getBlue(colorNormal) / 255f, ColorUtils.getAlpha(colorNormal) / 255f};
        this.colorHoveredf = new float[]{ColorUtils.getRed(colorHovered) / 255f, ColorUtils.getGreen(colorHovered) / 255f, ColorUtils.getBlue(colorHovered) / 255f, ColorUtils.getAlpha(colorHovered) / 255f};
        this.colorPressedf = new float[]{ColorUtils.getRed(colorPressed) / 255f, ColorUtils.getGreen(colorPressed) / 255f, ColorUtils.getBlue(colorPressed) / 255f, ColorUtils.getAlpha(colorPressed) / 255f};
    }

    /**
     * <h1>Create a new ColorPalette.</h1>
     * This color palette is used with animations, and the elements like BasicButton, BasicElement, and more.
     * <br> This method takes {@link OneColor} in ARGB format.
     *
     * @param colorNormal  the color of the element when it is not hovered or pressed.
     * @param colorHovered the color of the element when it is hovered.
     * @param colorPressed the color of the element when it is pressed.
     */
    public ColorPalette(OneColor colorNormal, OneColor colorHovered, OneColor colorPressed) {
        this(colorNormal.getRGB(), colorHovered.getRGB(), colorPressed.getRGB());
    }

    /**
     * <h1>Create a new ColorPalette.</h1>
     * This color palette is used with animations, and the elements like BasicButton, BasicElement, and more.
     * <br> This method takes {@link Color} in ARGB format. Disabled color is made from a darker version of the clicked color.
     *
     * @param colorNormal  the color of the element when it is not hovered or pressed.
     * @param colorHovered the color of the element when it is hovered.
     * @param colorPressed the color of the element when it is pressed.
     */
    public ColorPalette(Color colorNormal, Color colorHovered, Color colorPressed) {
        this(colorNormal.getRGB(), colorHovered.getRGB(), colorPressed.getRGB());
    }

    /**
     * <h1>Create a new ColorPalette.</h1>
     * This color palette is used with animations, and the elements like BasicButton, BasicElement, and more.
     * <br> This method takes {@link Color} in ARGB format.
     *
     * @param colorNormal   the color of the element when it is not hovered or pressed.
     * @param colorHovered  the color of the element when it is hovered.
     * @param colorPressed  the color of the element when it is pressed.
     * @param colorDisabled the color of the element when it is disabled.
     */
    public ColorPalette(Color colorNormal, Color colorHovered, Color colorPressed, Color colorDisabled) {
        this(colorNormal.getRGB(), colorHovered.getRGB(), colorPressed.getRGB());
    }

    /**
     * <h1>Create a new ColorPalette.</h1>
     * This color palette is used with animations, and the elements like BasicButton, BasicElement, and more.
     * <br> This method takes float arrays of the color between 0f and 1f, in [R, G, B, A] format.
     *
     * @param colorNormal  the color of the element when it is not hovered or pressed.
     * @param colorHovered the color of the element when it is hovered.
     * @param colorPressed the color of the element when it is pressed.
     */
    public ColorPalette(float[] colorNormal, float[] colorHovered, float[] colorPressed, float[] colorDisabled) {
        this.name = "Unnamed";
        this.colorNormalf = colorNormal;
        this.colorHoveredf = colorHovered;
        this.colorPressedf = colorPressed;
        this.colorNormal = ColorUtils.getColor(colorNormal[0], colorNormal[1], colorNormal[2], colorNormal[3]);
        this.colorHovered = ColorUtils.getColor(colorHovered[0], colorHovered[1], colorHovered[2], colorHovered[3]);
        this.colorPressed = ColorUtils.getColor(colorPressed[0], colorPressed[1], colorPressed[2], colorPressed[3]);
    }

    /**
     * Mutates this palette in place (used for theme switching so held references stay valid).
     */
    public void set(int colorNormal, int colorHovered, int colorPressed) {
        this.colorNormal = colorNormal;
        this.colorHovered = colorHovered;
        this.colorPressed = colorPressed;
        this.colorNormalf = toFloat(colorNormal);
        this.colorHoveredf = toFloat(colorHovered);
        this.colorPressedf = toFloat(colorPressed);
    }

    private static float[] toFloat(int argb) {
        return new float[]{
                ColorUtils.getRed(argb) / 255f,
                ColorUtils.getGreen(argb) / 255f,
                ColorUtils.getBlue(argb) / 255f,
                ColorUtils.getAlpha(argb) / 255f
        };
    }

    /**
     * Return the color of the element when it is not hovered or pressed in ARGB format.
     */
    public int getNormalColor() {
        return colorNormal;
    }

    /**
     * Return the color of the element when it is hovered in ARGB format.
     */
    public int getHoveredColor() {
        return colorHovered;
    }


    /**
     * Return the color of the element when it is pressed in ARGB format.
     */
    public int getPressedColor() {
        return colorPressed;
    }

    /**
     * Return the color of the element when it is not hovered or pressed in a float array (r,g,b,a).
     */
    public float[] getNormalColorf() {
        return colorNormalf;
    }

    /**
     * Return the color of the element when it is hovered in a float array (r,g,b,a).
     */
    public float[] getHoveredColorf() {
        return colorHoveredf;
    }

    /**
     * Return the color of the element when it is pressed in a float array (r,g,b,a).
     */
    public float[] getPressedColorf() {
        return colorPressedf;
    }

    @Override
    public String toString() {
        return "ColorPalette(name=" + name + ", normal=" + colorNormal + ", hovered=" + colorHovered + ", pressed=" + colorPressed + ")";
    }
}
