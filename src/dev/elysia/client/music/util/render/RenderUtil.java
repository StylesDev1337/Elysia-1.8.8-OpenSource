package dev.elysia.client.music.util.render;

import dev.elysia.client.music.nanovg.NanoUtil;
import cc.polyfrost.oneconfig.renderer.NanoVGHelper;
import dev.elysia.client.nvg.NanoVGQueue;
import net.minecraft.util.ResourceLocation;

import java.awt.Color;
import java.awt.image.BufferedImage;

/**
 * Aluminium MusicPlayer 的渲染接口 shim：全部转到 Elysia 的 NanoVG 队列上。
 */
public class RenderUtil {

    private static BufferedImage boundImage;

    public static void bindTexture(BufferedImage image) {
        boundImage = image;
    }

    public static BufferedImage getBoundImage() {
        return boundImage;
    }

    public static boolean hovering(float mouseX, float mouseY, float x, float y, float width, float height) {
        return mouseX >= x && mouseY >= y && mouseX < x + width && mouseY < y + height;
    }

    public static void drawImage(ResourceLocation resourceLocation, float x, float y, float imgWidth, float imgHeight) {
        drawImage(resourceLocation, x, y, imgWidth, imgHeight, Color.WHITE);
    }

    /** 从 classpath（/client/music/...）加载 PNG 图标并用 NanoVG 绘制，color 作为叠加色调。 */
    public static void drawImage(ResourceLocation resourceLocation, float x, float y, float imgWidth, float imgHeight, Color color) {
        if (resourceLocation == null || imgWidth <= 0 || imgHeight <= 0 || color.getAlpha() == 0) return;
        final String path = "/" + resourceLocation.getResourcePath();
        final int argb = color.getRGB();
        NanoVGQueue.nvg(() -> {
            long vg = NanoVGQueue.vg();
            NanoVGHelper.INSTANCE.drawImage(vg, path, x, y, imgWidth, imgHeight, argb);
        });
    }

    public static void drawImage(BufferedImage image, float x, float y, float imgWidth, float imgHeight) {
        NanoUtil.drawImage(image, x, y, imgWidth, imgHeight);
    }

    public static void scissorStart(double x, double y, double width, double height) {
        NanoUtil.scissorStart((float) x, (float) y, (float) width, (float) height);
    }

    public static void scissorEnd() {
        NanoUtil.scissorEnd();
    }

    public static void scaleStart(float x, float y, float scale) {
        NanoUtil.scaleStart(x, y, scale);
    }

    public static void scaleEnd() {
        NanoUtil.scaleEnd();
    }

    /** 注意：参数是 (x1, y1, x2, y2)。 */
    public static void drawRect(float x, float y, float x2, float y2, int color) {
        NanoUtil.drawRect(x, y, x2 - x, y2 - y, new Color(color, true));
    }
}
