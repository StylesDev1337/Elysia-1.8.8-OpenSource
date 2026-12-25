package dev.elysia.client.util.render;

import dev.elysia.client.nvg.NanoVGQueue;
import org.lwjgl.nanovg.NVGPaint;
import org.lwjgl.nanovg.NanoVG;
import org.lwjgl.system.MemoryStack;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.Random;

import static org.lwjgl.nanovg.NanoVG.*;

/**
 * 菜单壁纸引擎：
 * <ul>
 *   <li>从 {@link #WALLPAPERS} 里随机挑一张作为背景（{@link #shuffle()} 重新随机）；</li>
 *   <li>用 NanoVG 加载 JPEG/PNG，cover 铺满（裁边不拉伸）；</li>
 *   <li>{@link #render(float, float)} 在当前 NanoVG 帧里绘制。</li>
 * </ul>
 *
 * <p>调用点：{@code MainMenu} / {@code GuiAccounts} / {@code ModernMultiplayer} 的
 * {@code drawScreen} 里 {@code ElysiaClient.INSTANCE.wallpaperEngine.render(width, height)}，
 * 并在各自 {@code initGui()} 里调 {@code shuffle()} 以每次进入菜单换图。
 */
public class WallpaperEngine {

    /** 资源路径（classpath 根，即 src/main/resources 下）。 */
    private static final String[] WALLPAPERS = {
            "/client/image/background1.jpg",
            "/client/image/background2.jpg"
    };

    private final Random random = new Random();

    /** 当前选中的图片索引；-1 表示还没选过。 */
    private int currentIndex = -1;

    /** NanoVG image handle；0 表示未加载 / 加载失败。 */
    private int imageHandle = 0;
    /** 当前图片的像素宽高（由 nvgImageSize 读出）。 */
    private int imageW = 0, imageH = 0;

    /** 加载失败时避免每帧重复报错 / 重复读流。 */
    private boolean loadFailed = false;

    // ============================================================
    //  公开 API
    // ============================================================

    /**
     * 每次进入菜单时调用：重新随机一张，并释放旧纹理。
     * <p>如果没有可用的 NanoVG 上下文（比如在 initGui 阶段 vg 还没准备好），
     * 这里只改 currentIndex，实际加载留给第一次 render()。
     */
    public void shuffle() {
        releaseTexture();
        currentIndex = random.nextInt(WALLPAPERS.length);
        loadFailed = false;
    }

    /**
     * 在当前 NanoVG 帧里把壁纸铺满 (0,0)-(w,h)，cover 裁边不拉伸。
     * <p>必须在使用 NanoVG 的帧内调用（nvgBeginFrame 之后、nvgEndFrame 之前）。
     */
    public void render(float w, float h) {
        if (w <= 0f || h <= 0f) return;

        long vg = NanoVGQueue.vg();
        if (vg == 0L) return;                 // NanoVG 上下文未就绪

        // 首次渲染时若还没选图，随机挑一张
        if (currentIndex < 0) {
            currentIndex = random.nextInt(WALLPAPERS.length);
        }
        if (loadFailed) return;

        // 懒加载：第一次真正用到时才读图 + 建纹理
        ensureTexture(vg, WALLPAPERS[currentIndex]);
        if (imageHandle == 0) return;

        drawCover(vg, imageHandle, 0f, 0f, w, h);
    }

    /** 可选：手动指定固定索引（不常用）。 */
    public void setIndex(int index) {
        if (index < 0 || index >= WALLPAPERS.length) return;
        releaseTexture();
        currentIndex = index;
        loadFailed = false;
    }

    public int getCurrentIndex() {
        return currentIndex;
    }

    // ============================================================
    //  纹理加载
    // ============================================================

    private void ensureTexture(long vg, String resourcePath) {
        if (imageHandle != 0 || loadFailed) return;

        byte[] bytes = readResource(resourcePath);
        if (bytes == null) {
            System.err.println("[Elysia] Wallpaper not found: " + resourcePath);
            loadFailed = true;
            return;
        }

        // 原生 nvgCreateImageMem 只认 direct buffer：堆 ByteBuffer 的 address 字段是 0，
        // 传进去会在 lwjgl_nanovg.dll 里空指针读崩整个 JVM。
        ByteBuffer data = ByteBuffer.allocateDirect(bytes.length)
                .order(ByteOrder.nativeOrder())
                .put(bytes);
        ((Buffer) data).flip();

        int img = nvgCreateImageMem(vg, 0, data);
        if (img == 0) {
            System.err.println("[Elysia] nvgCreateImageMem failed: " + resourcePath);
            loadFailed = true;
            return;
        }

        // 读宽高
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer wBuf = stack.mallocInt(1);
            IntBuffer hBuf = stack.mallocInt(1);
            nvgImageSize(vg, img, wBuf, hBuf);
            imageW = wBuf.get(0);
            imageH = hBuf.get(0);
        }

        if (imageW <= 0 || imageH <= 0) {
            System.err.println("[Elysia] invalid image size for " + resourcePath);
            nvgDeleteImage(vg, img);
            loadFailed = true;
            return;
        }

        imageHandle = img;
    }

    private void releaseTexture() {
        if (imageHandle != 0) {
            long vg = NanoVGQueue.vg();
            if (vg != 0L) {
                try {
                    nvgDeleteImage(vg, imageHandle);
                } catch (Throwable ignored) {
                    // 上下文已销毁时可能抛异常，忽略
                }
            }
            imageHandle = 0;
            imageW = imageH = 0;
        }
    }

    private static byte[] readResource(String path) {
        try (InputStream in = WallpaperEngine.class.getResourceAsStream(path)) {
            if (in == null) return null;
            ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 16);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    // ============================================================
    //  cover 绘制
    // ============================================================

    /**
     * 把图片 cover 铺满 (dx,dy)-(dx+dw,dy+dh)，保持比例、裁边、不拉伸。
     * <p>核心：用 nvgImagePattern 的 (ox, oy, ex, ey) 让「图案缩放 + 偏移」对齐到目标矩形。
     */
    private void drawCover(long vg, int img, float dx, float dy, float dw, float dh) {
        if (img == 0 || imageW <= 0 || imageH <= 0) return;

        float imgAspect = (float) imageW / (float) imageH;
        float dstAspect = dw / dh;

        // 统一缩放：取「大的那一边」铺满
        float scale;
        if (imgAspect > dstAspect) {
            // 图更宽 → 以高度为基准，左右裁
            scale = dh / imageH;
        } else {
            // 图更高（或等比例）→ 以宽度为基准，上下裁
            scale = dw / imageW;
        }

        // 图案重复一次的区域大小（像素 × 缩放）
        float ex = imageW * scale;
        float ey = imageH * scale;

        // 让图案在目标矩形里居中（多出的部分自然溢出到 rect 外被裁剪）
        float ox = dx - (ex - dw) / 2f;
        float oy = dy - (ey - dh) / 2f;

        NVGPaint paint = NVGPaint.calloc();
        try {
            nvgImagePattern(vg, ox, oy, ex, ey, 0f, img, 1f, paint);

            nvgSave(vg);
            nvgBeginPath(vg);
            nvgRect(vg, dx, dy, dw, dh);
            nvgFillPaint(vg, paint);
            nvgFill(vg);
            nvgRestore(vg);
        } finally {
            paint.free();
        }
    }
}