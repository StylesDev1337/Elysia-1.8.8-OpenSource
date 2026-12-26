package dev.elysia.client.nvg.render;

/**
 * 毛玻璃背景渲染 —— NanoVG 版依赖 LWJGL3 原生库 + 自研 FBO 着色器管线，
 * 手机版（GLES / LWJGL2）不再提供，保留空壳：
 *
 * <ul>
 *   <li>{@link #isAvailable()} 恒为 {@code false}，所有 {@code if (BlurRenderer.isAvailable())} 分支自动回退纯色底；</li>
 *   <li>{@link #render} 空操作，直接调用它的地方不会报错。</li>
 * </ul>
 */
public final class BlurRenderer {

    private BlurRenderer() {}

    /** 不可用：回退为半透明圆角/直角底色。 */
    public static boolean isAvailable() {
        return false;
    }

    /** 空操作。 */
    public static void render(float x, float y, float w, float h, float radius) {
    }
}
