package dev.elysia.client.nvg.platform;

import dev.elysia.client.nvg.universal.UMatrixStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;

/** MC 1.8.9 GL platform implementation for the NanoVG renderer. */
public class GLPlatformImpl implements GLPlatform {

    @Override
    public void drawRect(float x, float y, float x2, float y2, int color) {
        if (x < x2) { float i = x; x = x2; x2 = i; }
        if (y < y2) { float i = y; y = y2; y2 = i; }

        float a = (float) (color >> 24 & 0xFF) / 255.0F;
        float r = (float) (color >> 16 & 0xFF) / 255.0F;
        float g = (float) (color >> 8 & 0xFF) / 255.0F;
        float b = (float) (color & 0xFF) / 255.0F;

        Tessellator tessellator = Tessellator.getInstance();
        WorldRenderer wr = tessellator.getWorldRenderer();
        GlStateManager.enableBlend();
        GlStateManager.disableTexture2D();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.color(r, g, b, a);
        wr.begin(7, DefaultVertexFormats.POSITION);
        wr.pos(x, y2, 0.0).endVertex();
        wr.pos(x2, y2, 0.0).endVertex();
        wr.pos(x2, y, 0.0).endVertex();
        wr.pos(x, y, 0.0).endVertex();
        tessellator.draw();
        GlStateManager.enableTexture2D();
        GlStateManager.disableBlend();
    }

    @Override
    public void enableStencil() {
        // MC 1.8.9 main framebuffer already has a DEPTH24_STENCIL8 renderbuffer.
    }

    @Override
    public float drawText(UMatrixStack matrixStack, String text, float x, float y, int color, boolean shadow) {
        return Minecraft.getMinecraft().fontRendererObj.drawString(text, x, y, color, shadow);
    }

    @Override
    public int getStringWidth(String text) {
        return (int) Minecraft.getMinecraft().fontRendererObj.getStringWidth(text);
    }
}
