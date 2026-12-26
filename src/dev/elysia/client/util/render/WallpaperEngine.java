package dev.elysia.client.util.render;

import dev.elysia.client.nvg.render.RenderUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.Random;

/**
 * 菜单壁纸引擎（GL 版，原 NanoVG 图片加载改为 DynamicTexture）：
 * <ul>
 *   <li>从 {@link #WALLPAPERS} 里随机挑一张作为背景（{@link #shuffle()} 重新随机）；</li>
 *   <li>用 {@link ImageIO} 解码 classpath 里的 JPEG/PNG，上传为原版 DynamicTexture；</li>
 *   <li>{@link #render(float, float)} 用 {@link RenderUtil#drawTexturedRect} 按 cover 铺满（裁边不拉伸）。</li>
 * </ul>
 *
 * <p>调用点：{@code MainMenu} / {@code GuiAccounts} / {@code ModernMultiplayer} 的
 * {@code drawScreen} 里 {@code ElysiaClient.INSTANCE.wallpaperEngine.render(width, height)}，
 * 并在各自 {@code initGui()} 里调 {@code shuffle()} 以每次进入菜单换图。
 */
public class WallpaperEngine {

    /** 资源路径（classpath 根，即 resources/ 下）。 */
    private static final String[] WALLPAPERS = {
            "/client/image/background1.jpg",
            "/client/image/background2.jpg"
    };

    private final Random random = new Random();

    /** 当前选中的图片索引；-1 表示还没选过。 */
    private int currentIndex = -1;

    /** 已上传的壁纸纹理。 */
    private ResourceLocation texture;
    private DynamicTexture dynamicTexture;
    private int imageW = 0, imageH = 0;

    /** 加载失败时避免每帧重复读流。 */
    private boolean loadFailed = false;

    // ============================================================
    //  公开 API
    // ============================================================

    /**
     * 每次进入菜单时调用：重新随机一张，并释放旧纹理。
     * 实际加载留给第一次 render()。
     */
    public void shuffle() {
        releaseTexture();
        currentIndex = random.nextInt(WALLPAPERS.length);
        loadFailed = false;
    }

    /** 把壁纸铺满 (0,0)-(w,h)，cover 裁边不拉伸。 */
    public void render(float w, float h) {
        if (w <= 0f || h <= 0f) return;

        // 首次渲染时若还没选图，随机挑一张
        if (currentIndex < 0) {
            currentIndex = random.nextInt(WALLPAPERS.length);
        }
        if (loadFailed) return;

        if (texture == null) {
            load(WALLPAPERS[currentIndex]);
        }
        if (texture == null || dynamicTexture == null || imageW <= 0 || imageH <= 0) return;

        drawCover(0f, 0f, w, h);
    }

    /** 手动指定固定索引（不常用）。 */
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

    private void load(String resourcePath) {
        if (texture != null || loadFailed) return;
        try (InputStream in = WallpaperEngine.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                System.err.println("[Elysia] Wallpaper not found: " + resourcePath);
                loadFailed = true;
                return;
            }
            BufferedImage img = ImageIO.read(in);
            if (img == null || img.getWidth() <= 0 || img.getHeight() <= 0) {
                System.err.println("[Elysia] Wallpaper decode failed: " + resourcePath);
                loadFailed = true;
                return;
            }
            imageW = img.getWidth();
            imageH = img.getHeight();
            dynamicTexture = new DynamicTexture(img);
            texture = Minecraft.getMinecraft().getTextureManager()
                    .getDynamicTextureLocation("elysia_wallpaper_" + currentIndex, dynamicTexture);
        } catch (Throwable t) {
            System.err.println("[Elysia] Wallpaper load failed: " + resourcePath);
            t.printStackTrace();
            loadFailed = true;
        }
    }

    private void releaseTexture() {
        if (texture != null) {
            try {
                Minecraft.getMinecraft().getTextureManager().deleteTexture(texture);
            } catch (Throwable ignored) {
            }
        }
        texture = null;
        dynamicTexture = null;
        imageW = imageH = 0;
    }

    // ============================================================
    //  cover 绘制
    // ============================================================

    /** 把图片 cover 铺满 (dx,dy)-(dx+dw,dy+dh)：按比例裁 UV，不拉伸。 */
    private void drawCover(float dx, float dy, float dw, float dh) {
        if (dynamicTexture == null || imageW <= 0 || imageH <= 0) return;

        float imgAspect = (float) imageW / (float) imageH;
        float dstAspect = dw / dh;

        float u0 = 0f, v0 = 0f, u1 = 1f, v1 = 1f;
        if (imgAspect > dstAspect) {
            // 图更宽 → 以高度为基准，左右裁
            float frac = dstAspect / imgAspect;
            u0 = (1f - frac) / 2f;
            u1 = 1f - u0;
        } else {
            // 图更高 → 以宽度为基准，上下裁
            float frac = imgAspect / dstAspect;
            v0 = (1f - frac) / 2f;
            v1 = 1f - v0;
        }

        RenderUtil.drawTexturedRect(dx, dy, dw, dh, u0, v0, u1, v1, dynamicTexture.getGlTextureId());
    }
}
