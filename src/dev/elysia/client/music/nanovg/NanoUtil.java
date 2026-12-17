package dev.elysia.client.music.nanovg;

import dev.elysia.client.nvg.NanoVGQueue;
import org.lwjgl.nanovg.NVGColor;
import org.lwjgl.nanovg.NVGPaint;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryUtil;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;

import static org.lwjgl.nanovg.NanoVG.*;

/**
 * Aluminium MusicPlayer 的 NanoVG 绘制工具（Elysia 版）。
 *
 * <p>Elysia 统一在一个 NanoVG 帧里绘制（{@code NanoVGQueue.flush()}），所以这里所有
 * 绘制方法都只是往 {@link NanoVGQueue} 里塞一个任务，在帧内按入队顺序依次执行；
 * 变换 / 裁剪用 NanoVG 自带的 save/restore 栈，跨任务保持顺序即可正常工作。
 */
public final class NanoUtil {

    private static final Map<BufferedImage, Integer> IMAGE_CACHE = new HashMap<>();

    private NanoUtil() {}

    public static void enqueue(Runnable task) {
        NanoVGQueue.nvg(task);
    }

    private static NVGColor allocColor(Color color) {
        NVGColor c = NVGColor.calloc();
        c.r(color.getRed() / 255f).g(color.getGreen() / 255f).b(color.getBlue() / 255f).a(color.getAlpha() / 255f);
        return c;
    }

    private static void fillColor(long vg, Color color) {
        NVGColor c = allocColor(color);
        nvgFillColor(vg, c);
        c.free();
    }

    // ============================================================
    //  基础图形
    // ============================================================

    public static void drawRect(float x, float y, float width, float height, Color color) {
        if (width <= 0 || height <= 0 || color.getAlpha() == 0) return;
        enqueue(() -> {
            long vg = NanoVGQueue.vg();
            nvgBeginPath(vg);
            nvgRect(vg, x, y, width, height);
            fillColor(vg, color);
            nvgFill(vg);
        });
    }

    public static void drawRoundedRect(float x, float y, float width, float height, float radius, Color color) {
        if (width <= 0 || height <= 0 || color.getAlpha() == 0) return;
        enqueue(() -> {
            long vg = NanoVGQueue.vg();
            nvgBeginPath(vg);
            nvgRoundedRect(vg, x, y, width, height, radius);
            fillColor(vg, color);
            nvgFill(vg);
        });
    }

    /** 四角半径顺序与 NanoVG 一致：leftTop, rightTop, rightBottom, leftBottom。 */
    public static void drawRoundedRect(float x, float y, float width, float height,
                                       float leftTop, float rightTop, float rightBottom, float leftBottom, Color color) {
        if (width <= 0 || height <= 0 || color.getAlpha() == 0) return;
        enqueue(() -> {
            long vg = NanoVGQueue.vg();
            nvgBeginPath(vg);
            nvgRoundedRectVarying(vg, x, y, width, height, leftTop, rightTop, rightBottom, leftBottom);
            fillColor(vg, color);
            nvgFill(vg);
        });
    }

    public static void drawCircle(float centerX, float centerY, float radius, Color color) {
        if (radius <= 0 || color.getAlpha() == 0) return;
        enqueue(() -> {
            long vg = NanoVGQueue.vg();
            nvgBeginPath(vg);
            nvgCircle(vg, centerX, centerY, radius);
            fillColor(vg, color);
            nvgFill(vg);
        });
    }

    public static void drawGradientRectV(float x, float y, float width, float height, Color top, Color bottom) {
        if (width <= 0 || height <= 0) return;
        enqueue(() -> {
            long vg = NanoVGQueue.vg();
            NVGColor c1 = allocColor(top);
            NVGColor c2 = allocColor(bottom);
            NVGPaint paint = NVGPaint.calloc();
            nvgLinearGradient(vg, x, y, x, y + height, c1, c2, paint);
            nvgBeginPath(vg);
            nvgRect(vg, x, y, width, height);
            nvgFillPaint(vg, paint);
            nvgFill(vg);
            paint.free();
            c1.free();
            c2.free();
        });
    }

    /** 圆角矩形内的垂直渐变（top 在上，bottom 在下）。 */
    public static void drawGradientRoundedRectV(float x, float y, float width, float height, float radius,
                                                Color top, Color bottom) {
        if (width <= 0 || height <= 0) return;
        enqueue(() -> {
            long vg = NanoVGQueue.vg();
            NVGColor c1 = allocColor(top);
            NVGColor c2 = allocColor(bottom);
            NVGPaint paint = NVGPaint.calloc();
            nvgLinearGradient(vg, x, y, x, y + height, c1, c2, paint);
            nvgBeginPath(vg);
            nvgRoundedRect(vg, x, y, width, height, radius);
            nvgFillPaint(vg, paint);
            nvgFill(vg);
            paint.free();
            c1.free();
            c2.free();
        });
    }

    /** 圆角矩形内的对角渐变：左上 start → 右下 end。 */
    public static void drawGradientRoundedRectCornerLR(float x, float y, float width, float height, float radius,
                                                       Color topLeft, Color bottomRight) {
        if (width <= 0 || height <= 0) return;
        enqueue(() -> {
            long vg = NanoVGQueue.vg();
            Color mid = dev.elysia.client.music.util.render.ColorUtil.interpolateColorC(topLeft, bottomRight, 0.5f);
            NVGColor c1 = allocColor(topLeft);
            NVGColor c2 = allocColor(bottomRight);
            NVGPaint paint = NVGPaint.calloc();
            nvgLinearGradient(vg, x, y, x + width, y + height, c1, c2, paint);
            nvgBeginPath(vg);
            nvgRoundedRect(vg, x, y, width, height, radius);
            nvgFillPaint(vg, paint);
            nvgFill(vg);
            paint.free();
            c1.free();
            c2.free();
        });
    }

    // ============================================================
    //  变换
    // ============================================================

    public static void scaleStart(float centerX, float centerY, float scale) {
        enqueue(() -> {
            long vg = NanoVGQueue.vg();
            nvgSave(vg);
            nvgTranslate(vg, centerX, centerY);
            nvgScale(vg, scale, scale);
            nvgTranslate(vg, -centerX, -centerY);
        });
    }

    public static void scaleEnd() {
        enqueue(() -> nvgRestore(NanoVGQueue.vg()));
    }

    public static void rotateStart(float centerX, float centerY, float angle) {
        enqueue(() -> {
            long vg = NanoVGQueue.vg();
            nvgSave(vg);
            nvgTranslate(vg, centerX, centerY);
            nvgRotate(vg, (float) Math.toRadians(angle));
            nvgTranslate(vg, -centerX, -centerY);
        });
    }

    public static void rotateEnd() {
        enqueue(() -> nvgRestore(NanoVGQueue.vg()));
    }

    public static void transformStart(float x, float y) {
        enqueue(() -> {
            long vg = NanoVGQueue.vg();
            nvgSave(vg);
            nvgTranslate(vg, x, y);
        });
    }

    public static void transformEnd() {
        enqueue(() -> nvgRestore(NanoVGQueue.vg()));
    }

    /** 嵌套平移（用于页面滑动切换动画，替代原本的 GL11.glTranslatef）。 */
    public static void translateStart(float dx, float dy) {
        enqueue(() -> {
            long vg = NanoVGQueue.vg();
            nvgSave(vg);
            nvgTranslate(vg, dx, dy);
        });
    }

    public static void translateEnd() {
        enqueue(() -> nvgRestore(NanoVGQueue.vg()));
    }

    // ============================================================
    //  裁剪
    // ============================================================

    public static void scissorStart(float x, float y, float width, float height) {
        scissorStart(x, y, width, height, true);
    }

    public static void scissorStart(float x, float y, float width, float height, boolean reset) {
        enqueue(() -> {
            long vg = NanoVGQueue.vg();
            nvgSave(vg);
            if (reset) {
                nvgScissor(vg, x, y, width, height);
            } else {
                nvgIntersectScissor(vg, x, y, width, height);
            }
        });
    }

    public static void scissorEnd() {
        enqueue(() -> nvgRestore(NanoVGQueue.vg()));
    }

    // ============================================================
    //  位图（封面 / 头像 / 二维码）
    // ============================================================

    private static int uploadImage(long vg, BufferedImage image) {
        if (image == null) return 0;
        Integer cached = IMAGE_CACHE.get(image);
        if (cached != null && cached > 0) return cached;
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (!ImageIO.write(image, "png", out)) return 0;
            byte[] bytes = out.toByteArray();

            ByteBuffer data = MemoryUtil.memAlloc(bytes.length);
            try {
                data.put(bytes).flip();
                int[] w = {0}, h = {0}, c = {0};
                ByteBuffer rgba = STBImage.stbi_load_from_memory(data, w, h, c, 4);
                if (rgba == null) return 0;
                int id = nvgCreateImageRGBA(vg, w[0], h[0], 0, rgba);
                // NanoVG 接管了 stbi 分配的像素内存（nvgDeleteImage 时释放）
                if (id > 0) IMAGE_CACHE.put(image, id);
                return id;
            } finally {
                MemoryUtil.memFree(data);
            }
        } catch (Throwable t) {
            return 0;
        }
    }

    /** 直接绘制 BufferedImage（不裁剪）。 */
    public static void drawImage(BufferedImage image, float x, float y, float width, float height) {
        drawRoundImage(image, x, y, width, height, 0f, 1f);
    }

    /** 圆角绘制 BufferedImage，alpha 为 0~1 不透明度。 */
    public static void drawRoundImage(BufferedImage image, float x, float y, float width, float height,
                                      float radius, float alpha) {
        if (image == null || width <= 0 || height <= 0 || alpha <= 0f) return;
        enqueue(() -> {
            long vg = NanoVGQueue.vg();
            int id = uploadImage(vg, image);
            if (id <= 0) return;
            NVGPaint paint = NVGPaint.calloc();
            nvgImagePattern(vg, x, y, width, height, 0f, id, 1f, paint);
            int a = Math.max(0, Math.min(255, (int) (alpha * 255f)));
            nvgRGBA((byte) 255, (byte) 255, (byte) 255, (byte) a, paint.innerColor());
            nvgBeginPath(vg);
            if (radius > 0f) {
                nvgRoundedRect(vg, x, y, width, height, radius);
            } else {
                nvgRect(vg, x, y, width, height);
            }
            nvgFillPaint(vg, paint);
            nvgFill(vg);
            paint.free();
        });
    }
}
