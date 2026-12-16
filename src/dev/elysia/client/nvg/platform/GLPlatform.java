package dev.elysia.client.nvg.platform;

import dev.elysia.client.nvg.universal.UMatrixStack;

/**
 * Minimal GL platform abstraction for the NanoVG renderer.
 * Stripped from OneConfig - no config/GUI dependency.
 */
public interface GLPlatform {
    void drawRect(float x, float y, float x2, float y2, int color);

    void enableStencil();

    default float drawText(String text, float x, float y, int color, boolean shadow) {
        return drawText(null, text, x, y, color, shadow);
    }

    float drawText(UMatrixStack matrixStack, String text, float x, float y, int color, boolean shadow);

    int getStringWidth(String text);
}
