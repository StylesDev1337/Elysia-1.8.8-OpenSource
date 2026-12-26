package dev.elysia.client.module.impl.render.targethud;

import dev.elysia.client.nvg.NanoVGQueue;
import dev.elysia.client.nvg.font.Font;
import dev.elysia.client.nvg.font.Fonts;
import dev.elysia.client.nvg.render.RenderUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.renderer.ThreadDownloadImageData;
import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.item.ItemSword;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.BufferUtils;
import org.lwjgl.nanovg.NVGPaint;
import org.lwjgl.nanovg.NanoVG;

import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * TargetHUD 共享助手（移植自 Hazel-NextGen / Southside 的 TargetHudUtil）：
 * 文字（y 为垂直中线）、血条颜色、截断、可变圆角矩形、玩家头像、格挡判定。
 *
 * <p>头像改为 NanoVG 图片而不是 GL 纹理：这样 OneConfig HUD 的 Scale
 * 变换（NanoVG 坐标系）能同时缩小头像，且绘制顺序在卡片背景之上。
 */
public final class TargetHudUtil {

    public static final Font SEMIBOLD = RenderUtil.FONT_SEMIBOLD;
    public static final Font REGULAR = RenderUtil.FONT_REGULAR;
    /** 数值专用等宽字体：血量/护甲/百分比逐位对齐，动画时不左右跳动。 */
    public static final Font MONO = Fonts.MONO;
    public static final Font MONO_BOLD = Fonts.SPACE_GROTESK_BOLD;

    /** Southside Theme 主色近似值（Compact/Pill 的标题文字色）。 */
    public static final int ACCENT = 0xFF4A90D9;

    private static final Minecraft mc = Minecraft.getMinecraft();

    private TargetHudUtil() {}

    // ============================================================
    //  文字（y = 垂直中线）
    // ============================================================

    public static void text(String text, float x, float y, int color, float size, Font font) {
        if (text == null || text.isEmpty()) return;
        RenderUtil.drawStringVCentered(text, x, y, color, size, font);
    }

    public static float textWidth(String text, float size, Font font) {
        if (text == null || text.isEmpty()) return 0f;
        return RenderUtil.getStringWidth(text, size, font);
    }

    public static float textHeight(float size, Font font) {
        return RenderUtil.getTextHeight(size, font);
    }

    /** 二分截断：超宽时以 "..." 结尾（Southside formatText 的直译）。 */
    public static String truncate(String text, float size, Font font, float maxWidth) {
        if (text == null) return "";
        if (textWidth(text, size, font) <= maxWidth) return text;
        if (textWidth("...", size, font) > maxWidth) return "";
        int lo = 0;
        int hi = text.length();
        while (lo < hi) {
            int mid = lo + hi + 1 >>> 1;
            String candidate = text.substring(0, mid) + "...";
            if (textWidth(candidate, size, font) <= maxWidth) lo = mid;
            else hi = mid - 1;
        }
        return text.substring(0, lo) + "...";
    }

    /** 血条颜色（Southside: Color.HSBtoRGB(pct / 3, 1, 1)）。 */
    public static int healthColor(float pct) {
        return java.awt.Color.HSBtoRGB(Math.max(0f, pct) / 3f, 1, 1);
    }

    /** 四角独立圆角的矩形（标题栏等）。 */
    public static void roundedRectVaried(float x, float y, float w, float h, int color,
                                         float rTL, float rTR, float rBR, float rBL) {
        if (w <= 0 || h <= 0 || (color >>> 24) == 0) return;
        RenderUtil.drawRoundedRectVaried(x, y, w, h, color, rTL, rTR, rBR, rBL);
    }

    // ============================================================
    //  玩家头像（脸部 + 帽子层，最近邻放大，NVG 图片缓存）
    // ============================================================

    private static final int FACE_SCALE = 8;   // 8x8 -> 64x64，保持像素清晰
    private static final int MAX_CACHE = 32;
    private static final Map<UUID, Head> HEADS = new HashMap<>();
    private static final Field SKIN_IMAGE_FIELD;

    static {
        Field f = null;
        try {
            f = ThreadDownloadImageData.class.getDeclaredField("bufferedImage");
            f.setAccessible(true);
        } catch (Exception e) {
            System.err.println("[Elysia] TargetHudUtil: cannot access skin image field: " + e);
        }
        SKIN_IMAGE_FIELD = f;
    }

    private static final class Head {
        BufferedImage source;
        int img = -1;
    }

    /** 按纹理位置缓存已解码的皮肤图像，避免每帧重建 BufferedImage / 重传 GPU 纹理。 */
    private static final Map<ResourceLocation, SkinSnapshot> SKIN_SNAPSHOTS = new HashMap<>();

    private static final class SkinSnapshot {
        Object sourceKey;
        BufferedImage image;
    }

    /** 在 (x, y) 处绘制 size 大小的玩家头像；皮肤未就绪时静默跳过，下一帧重试。 */
    public static void drawFace(AbstractClientPlayer player, float x, float y, float size) {
        if (player == null || mc.getTextureManager() == null) return;

        if (HEADS.size() > MAX_CACHE) HEADS.clear();
        final Head head = HEADS.computeIfAbsent(player.getUniqueID(), u -> new Head());

        BufferedImage skin = readSkin(player);
        if (skin != null && skin != head.source) {
            head.source = skin;
            final int[] rgba = composeFace(skin);
            NanoVGQueue.nvg(() -> {
                long vg = NanoVGQueue.vg();
                if (head.img != -1) NanoVG.nvgDeleteImage(vg, head.img);
                ByteBuffer buf = BufferUtils.createByteBuffer(rgba.length * 4).order(ByteOrder.nativeOrder());
                for (int p : rgba) {
                    buf.put((byte) (p >> 16)); // R
                    buf.put((byte) (p >> 8));  // G
                    buf.put((byte) (p));       // B
                    buf.put((byte) (p >>> 24)); // A
                }
                buf.flip();
                head.img = NanoVG.nvgCreateImageRGBA(vg, 8 * FACE_SCALE, 8 * FACE_SCALE,
                        NanoVG.NVG_IMAGE_GENERATE_MIPMAPS, buf);
            });
        }

        if (head.img == -1) return; // 创建任务排队中，下帧可见
        final int img = head.img;
        NanoVGQueue.nvg(() -> {
            long vg = NanoVGQueue.vg();
            NVGPaint paint = NVGPaint.calloc();
            try {
                NanoVG.nvgSave(vg);
                NanoVG.nvgBeginPath(vg);
                NanoVG.nvgImagePattern(vg, x, y, size, size, 0f, img, 1f, paint);
                NanoVG.nvgRect(vg, x, y, size, size);
                NanoVG.nvgFillPaint(vg, paint);
                NanoVG.nvgFill(vg);
                NanoVG.nvgRestore(vg);
            } finally {
                paint.free();
            }
        });
    }

    /** 取皮肤 BufferedImage：下载皮肤(反射) / 动态纹理 / 资源默认皮肤。 */
    private static BufferedImage readSkin(AbstractClientPlayer player) {
        ResourceLocation loc;
        try {
            loc = player.getLocationSkin();
        } catch (Exception e) {
            return null;
        }
        ITextureObject tex;
        try {
            tex = mc.getTextureManager().getTexture(loc);
        } catch (Exception e) {
            tex = null;
        }

        if (SKIN_SNAPSHOTS.size() > 64) SKIN_SNAPSHOTS.clear();
        SkinSnapshot snap = SKIN_SNAPSHOTS.get(loc);
        if (snap == null) {
            snap = new SkinSnapshot();
            SKIN_SNAPSHOTS.put(loc, snap);
        }

        if (tex instanceof ThreadDownloadImageData && SKIN_IMAGE_FIELD != null) {
            try {
                BufferedImage img = (BufferedImage) SKIN_IMAGE_FIELD.get(tex);
                if (img != null) {
                    snap.sourceKey = img;
                    snap.image = img;
                }
                return img;
            } catch (Exception e) {
                return null;
            }
        }
        if (tex instanceof DynamicTexture) {
            int[] data = ((DynamicTexture) tex).getTextureData();
            if (data == snap.sourceKey && snap.image != null) return snap.image;
            BufferedImage img = imageFromData(data);
            snap.sourceKey = data;
            snap.image = img;
            return img;
        }

        // 默认皮肤（steve/alex）：静态资源，按纹理对象缓存一次
        if (snap.sourceKey == tex && snap.image != null) return snap.image;
        try {
            int[] data = TextureUtil.readImageData(mc.getResourceManager(), loc);
            BufferedImage img = data == null ? null : imageFromData(data);
            snap.sourceKey = tex;
            snap.image = img;
            return img;
        } catch (Exception e) {
            return null; // 皮肤尚未下载完成，下一帧重试
        }
    }

    private static BufferedImage imageFromData(int[] data) {
        if (data == null || data.length == 0) return null;
        int w = Math.max(8, (int) Math.round(Math.sqrt(data.length)));
        if (w * w != data.length) w = 64;
        BufferedImage img = new BufferedImage(w, data.length / w, BufferedImage.TYPE_INT_ARGB);
        img.setRGB(0, 0, w, data.length / w, data, 0, w);
        return img;
    }

    /** 裁脸部 (8,8) + 帽子层 (40,8)，帽子按 alpha 混合，最近邻放大。 */
    private static int[] composeFace(BufferedImage skin) {
        int[] base = new int[64];
        skin.getRGB(8, 8, 8, 8, base, 0, 8);
        int[] composed = base.clone();

        if (skin.getHeight() >= 16) {
            int[] hat = new int[64];
            skin.getRGB(40, 8, 8, 8, hat, 0, 8);
            for (int i = 0; i < 64; i++) {
                int h = hat[i], b = composed[i];
                int ha = h >>> 24;
                if (ha == 255) {
                    composed[i] = h;
                } else if (ha > 0) {
                    int ba = b >>> 24;
                    int alpha = ha + ba * (255 - ha) / 255;
                    int out = 0;
                    for (int shift = 16; shift >= 0; shift -= 8) {
                        int hc = (h >> shift) & 0xFF, bc = (b >> shift) & 0xFF;
                        int c = (hc * ha + bc * ba * (255 - ha) / 255) / Math.max(1, alpha);
                        out |= c << shift;
                    }
                    composed[i] = out | (alpha << 24);
                }
            }
        }

        int out = 8 * FACE_SCALE;
        int[] result = new int[out * out];
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                int p = composed[y * 8 + x];
                for (int dy = 0; dy < FACE_SCALE; dy++) {
                    int row = (y * FACE_SCALE + dy) * out;
                    for (int dx = 0; dx < FACE_SCALE; dx++) {
                        result[row + x * FACE_SCALE + dx] = p;
                    }
                }
            }
        }
        return result;
    }

    // ============================================================
    //  格挡率（Southside / TargetHudBlockRate 用）
    // ============================================================

    /** 1.8.9 没有盾牌，用剑右键格挡判定。 */
    public static boolean isBlockingWithSword(AbstractClientPlayer player) {
        return player != null && player.isUsingItem()
                && player.getItemInUse() != null
                && player.getItemInUse().getItem() instanceof ItemSword;
    }
}
