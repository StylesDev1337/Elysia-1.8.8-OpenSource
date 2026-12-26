package dev.elysia.client.nvg;

import org.jetbrains.annotations.NotNull;

/**
 * NanoVG 渲染层已剥离（手机版走原版 GL 管线）。
 *
 * <p>这里只保留原先被各模块引用的 {@link GradientDirection} 枚举
 * （{@code NanoVGHelper.GradientDirection.RIGHT} 等写法保持不变），
 * 供 {@code RenderUtil.drawGradientRoundedRect} 等渐变接口使用。
 */
public interface NanoVGHelper {

    enum GradientDirection {
        /** Top to bottom */
        DOWN,
        /** Bottom to top */
        UP,
        /** Left to right */
        LEFT,
        /** Right to left */
        RIGHT,
        /** Top left to bottom right */
        DIAGONAL_DOWN,
        /** Bottom right to top left */
        DIAGONAL_UP;

        /**
         * 根据矩形位置与方向返回渐变起点/终点坐标。
         *
         * @return float array of positions, in the order of sx, sy, ex, ey
         */
        public static float[] getValues(float x, float y, float width, float height, @NotNull GradientDirection direction) {
            switch (direction) {
                case DOWN:
                default:
                    return new float[]{x, y, x, y + height};
                case UP:
                    return new float[]{x, y + height, x, y};
                case LEFT:
                    return new float[]{x + width, y, x, y};
                case RIGHT:
                    return new float[]{x, y, x + width, y};
                case DIAGONAL_DOWN:
                    return new float[]{x, y, x + width, y + height};
                case DIAGONAL_UP:
                    return new float[]{x, y + height, x + width, y};
            }
        }
    }
}
