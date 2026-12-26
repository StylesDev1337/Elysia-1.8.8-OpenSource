package dev.elysia.client.util.render;

import dev.elysia.client.nvg.NanoVGQueue;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import org.lwjgl.opengl.GL11;

/**
 * 原版物品图标绘制工具。
 *
 * <p>物品图标只能走 GL（{@code RenderItem}），所以这里用
 * {@link NanoVGQueue#glAfter(Runnable)} 把绘制塞进 NanoVG 帧之后的 GL 队列，
 * 保证叠在 NanoVG 卡片/背景之上。
 *
 * <p>坐标系：屏幕逻辑像素（与 GuiScreen / RenderUtil 一致），
 * 未乘 GUI Scale；内部会按你传的 size 缩放（默认 16 = 原版图标尺寸）。
 */
public final class ItemUtil {

    private static final Minecraft mc = Minecraft.getMinecraft();

    private ItemUtil() {}

    // ============================================================
    //  对外入口
    // ============================================================

    /** 画一个 Block 的图标。 */
    public static void draw(Block block, float x, float y) {
        if (block == null) return;
        draw(new ItemStack(block), x, y, 16f);
    }

    /** 画一个 Block 的图标，指定大小。 */
    public static void draw(Block block, float x, float y, float size) {
        if (block == null) return;
        draw(new ItemStack(block), x, y, size);
    }

    /** 画一个 Item 的图标。 */
    public static void draw(Item item, float x, float y) {
        if (item == null) return;
        draw(new ItemStack(item), x, y, 16f);
    }

    /** 画一个 Item 的图标，指定大小。 */
    public static void draw(Item item, float x, float y, float size) {
        if (item == null) return;
        draw(new ItemStack(item), x, y, size);
    }

    /** 画一个 ItemStack 的图标（默认 16px，含数量/耐久叠加层）。 */
    public static void draw(ItemStack stack, float x, float y) {
        draw(stack, x, y, 16f);
    }

    /** 画一个 ItemStack 的图标，指定大小（含数量/耐久叠加层）。 */
    public static void draw(ItemStack stack, float x, float y, float size) {
        if (stack == null) return;
        draw(stack, x, y, size, true, true);
    }

    /**
     * 画一个 ItemStack 的图标，完全控制是否画叠加层。
     *
     * @param stack  物品
     * @param x      屏幕逻辑 x
     * @param y      屏幕逻辑 y
     * @param size   目标尺寸（16 = 原版，32 = 2 倍，48 = 3 倍...）
     * @param count  是否画数量
     * @param effects 是否画附魔光效
     */
    public static void draw(ItemStack stack, float x, float y, float size,
                            boolean count, boolean effects) {
        if (stack == null) return;

        final float scale = size / 16f;
        NanoVGQueue.glAfter(() -> renderGl(stack, x, y, scale, count, effects));
    }

    // ============================================================
    //  GL 渲染
    // ============================================================

    private static void renderGl(ItemStack stack, float x, float y, float scale,
                                 boolean count, boolean effects) {
        RenderItem ri = mc.getRenderItem();
        if (ri == null) return;

        // glAfter 在 nvgEndFrame + glPopAttrib 之后执行，此时投影不一定是 GUI 正交，
        // 必须重建为逻辑像素坐标系（否则图标会错位或直接不显示）。
        ScaledResolution sr = new ScaledResolution(mc);
        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        GlStateManager.ortho(0.0D, sr.getScaledWidth_double(), sr.getScaledHeight_double(),
                0.0D, 1000.0D, 3000.0D);
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        GlStateManager.translate(0.0F, 0.0F, -2000.0F);

        try {
            GlStateManager.pushMatrix();
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            GlStateManager.enableAlpha();
            GlStateManager.alphaFunc(516, 0.1F);
            GlStateManager.enableRescaleNormal();
            GlStateManager.enableTexture2D();
            RenderHelper.enableGUIStandardItemLighting();

            GlStateManager.translate(x, y, 0f);
            GlStateManager.scale(scale, scale, 1f);

            ri.zLevel = 0f;

            if (effects) {
                ri.renderItemAndEffectIntoGUI(stack, 0, 0);
            } else {
                ri.renderItemIntoGUI(stack, 0, 0);
            }
            if (count) {
                ri.renderItemOverlays(mc.fontRendererObj, stack, 0, 0);
            }

            RenderHelper.disableStandardItemLighting();
            GlStateManager.disableRescaleNormal();
            GlStateManager.disableAlpha();
            GlStateManager.disableBlend();
            GlStateManager.popMatrix();
        } finally {
            GlStateManager.matrixMode(GL11.GL_MODELVIEW);
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(GL11.GL_PROJECTION);
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(GL11.GL_MODELVIEW);
            GlStateManager.color(1f, 1f, 1f, 1f);
        }
    }
}