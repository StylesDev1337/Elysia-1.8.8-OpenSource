package dev.elysia.client.hud.impl;

import cc.polyfrost.oneconfig.libs.universal.UResolution;
import dev.elysia.client.hud.ModuleHud;
import dev.elysia.client.module.Module;
import dev.elysia.client.nvg.NanoVGQueue;
import cc.polyfrost.oneconfig.renderer.font.Fonts;
import dev.elysia.client.nvg.render.BlurRenderer;
import dev.elysia.client.nvg.render.RenderUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.item.ItemTool;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;

/**
 * Equipment HUD —— 圆角毛玻璃背景 + 顶部通栏标题 + 平铺盔甲与最佳武器图标。
 */
public class EquipmentHud extends ModuleHud {

    // 排版（Space Grotesk：标题 11.5 Bold，标题栏 19 高，图标行上下留白 6）
    private static final float PAD_X = 8f;
    private static final float PAD_Y = 6f;
    private static final float TITLE_H = 19f;
    private static final float ICON_SIZE = 20f;
    private static final float ICON_GAP = 4f;
    private static final float RADIUS = 8f;
    private static final float TITLE_FONT = 11.5f;

    private static final int BG_COLOR = 0x59141414;        // 35% alpha
    private static final int TITLE_COLOR = 0x80141414;     // 50% alpha
    private static final int TEXT_COLOR = 0xFFFFFFFF;

    private final List<ItemStack> items = new ArrayList<>();

    public EquipmentHud(Module owner) {
        super(owner, 4);
    }

    @Override
    protected void update() {
        items.clear();
        if (mc.thePlayer == null) return;

        // 盔甲 4 件：头、胸、腿、脚
        for (int i = 3; i >= 0; i--) {
            ItemStack stack = mc.thePlayer.inventory.armorItemInSlot(i);
            if (stack != null) items.add(stack);
        }

        // 最佳武器（剑/工具）
        ItemStack best = findBestWeapon();
        if (best != null) items.add(best);
    }

    private ItemStack findBestWeapon() {
        ItemStack best = null;
        float bestScore = -1f;
        for (int i = 0; i < mc.thePlayer.inventory.mainInventory.length; i++) {
            ItemStack s = mc.thePlayer.inventory.mainInventory[i];
            if (s == null) continue;
            float score = weaponScore(s);
            if (score > bestScore) {
                bestScore = score;
                best = s;
            }
        }
        return best;
    }

    private float weaponScore(ItemStack stack) {
        if (stack.getItem() instanceof ItemSword) {
            return 100f + ((ItemSword) stack.getItem()).getDamageVsEntity();
        }
        if (stack.getItem() instanceof ItemTool) {
            return 50f + ((ItemTool) stack.getItem()).getDamageVsEntity();
        }
        return -1f;
    }

    // ============================================================
    //  尺寸测量
    // ============================================================

    @Override
    public void measure() {
        if (mc == null || mc.theWorld == null || mc.thePlayer == null) {
            width = 80f;
            height = TITLE_H + ICON_SIZE + PAD_Y * 2f;
            return;
        }

        float titleW;
        try {
            titleW = RenderUtil.getStringWidth("Equipment", TITLE_FONT, Fonts.SPACE_GROTESK_BOLD);
        } catch (Throwable t) {
            titleW = "Equipment".length() * TITLE_FONT * 0.55f;
        }

        float contentW = items.isEmpty() ? 0f
                : items.size() * ICON_SIZE + (items.size() - 1) * ICON_GAP;

        width = Math.max(titleW, contentW) + PAD_X * 2f;
        height = TITLE_H + ICON_SIZE + PAD_Y * 2f;
    }

    // ============================================================
    //  绘制
    // ============================================================

    @Override
    public void render(float x, float y) {
        // 背景：圆角毛玻璃 35% alpha（GL 队列，nvg 帧前）
        if (BlurRenderer.isAvailable()) {
            final float sx = x, sy = y, sw = width, sh = height;
            NanoVGQueue.gl(() -> BlurRenderer.render(sx, sy, sw, sh, RADIUS));
        }
        RenderUtil.drawRoundedRect(x, y, width, height, RADIUS, BG_COLOR);

        // 标题栏：上圆下直，50% alpha
        RenderUtil.drawRoundedRectVaried(x, y, width, TITLE_H, TITLE_COLOR,
                RADIUS, RADIUS, 0f, 0f);

        // 标题文字居中
        float titleTextW = RenderUtil.getStringWidth("Equipment", TITLE_FONT, Fonts.SPACE_GROTESK_BOLD);
        float titleTextX = x + (width - titleTextW) / 2f;
        float titleTextY = y + (TITLE_H - RenderUtil.getTextHeight(TITLE_FONT, Fonts.SPACE_GROTESK_BOLD)) / 2f;
        RenderUtil.drawString("Equipment", titleTextX, titleTextY, TEXT_COLOR, TITLE_FONT, Fonts.SPACE_GROTESK_BOLD, false);

        if (items.isEmpty()) return;

        float contentW = items.size() * ICON_SIZE + (items.size() - 1) * ICON_GAP;
        final float iconStartX = x + (width - contentW) / 2f;
        final float iconStartY = y + TITLE_H + PAD_Y;
        final List<ItemStack> snapshot = new ArrayList<>(items);
        final float hudScale = this.renderScale;
        final float hudX = x, hudY = y;

        // 图标：glAfter，在 nvg 帧之后画，盖在背景和标题之上
        NanoVGQueue.glAfter(() -> drawItemRow(hudX, hudY, iconStartX, iconStartY, snapshot, hudScale));
    }

    /**
     * 用原版 GL 管线画一行物品图标。
     *
     * <p>坐标约定：HUD 的 render(x, y) 收到的是缩放后的逻辑坐标；NanoVG 背景/
     * 标题由基类以 (x, y) 为锚点做 nvgScale，而这里的 GL 图标不受 NanoVG 变换影响，
     * 因此需要以同样的锚点手动施加 hudScale。
     *
     * <p>关键：正交投影就是逻辑坐标系（0..scaledWidth），坐标绝不能再乘 guiScale，
     * 否则图标会被推到屏幕外——这正是之前"图标不显示"的原因。
     */
    private static void drawItemRow(float hudX, float hudY, float startX, float startY,
                                    List<ItemStack> items, float hudScale) {
        if (items.isEmpty()) return;

        // 重建 GUI 2D 正交投影（nvgEndFrame + glPopAttrib 后投影不是 GUI 正交）
        Minecraft mc = Minecraft.getMinecraft();
        ScaledResolution sr = new ScaledResolution(mc);
        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.loadIdentity();
        GlStateManager.ortho(0.0D, sr.getScaledWidth_double(), sr.getScaledHeight_double(), 0.0D, 1000.0D, 3000.0D);
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.loadIdentity();
        GlStateManager.translate(0.0F, 0.0F, -2000.0F);

        RenderItem itemRenderer = mc.getRenderItem();
        if (itemRenderer == null) return;

        float s = hudScale;
        float iconScreenSize = ICON_SIZE * s;          // 图标在逻辑屏幕上的边长
        float iconScale = iconScreenSize / 16f;        // 16px 原版图标 -> 目标边长
        float gap = ICON_GAP * s;

        GlStateManager.pushMatrix();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.enableAlpha();
        GlStateManager.alphaFunc(516, 0.1F);
        GlStateManager.enableRescaleNormal();
        RenderHelper.enableGUIStandardItemLighting();
        itemRenderer.zLevel = 0f;
        GlStateManager.color(1f, 1f, 1f, 1f);

        float offsetX = 0f;
        for (ItemStack stack : items) {
            if (stack == null) continue;

            // 与 ModuleHud.draw 中 nvg 的 (translate(x,y) scale(s) translate(-x,-y)) 等价
            float px = hudX + (startX + offsetX - hudX) * s;
            float py = hudY + (startY - hudY) * s;

            GlStateManager.pushMatrix();
            GlStateManager.translate(px, py, 0f);
            GlStateManager.scale(iconScale, iconScale, 1f);
            itemRenderer.renderItemAndEffectIntoGUI(stack, 0, 0);
            GlStateManager.popMatrix();

            offsetX += (ICON_SIZE + ICON_GAP) * s;
        }

        RenderHelper.disableStandardItemLighting();
        GlStateManager.disableAlpha();
        GlStateManager.disableRescaleNormal();
        GlStateManager.disableBlend();
        GlStateManager.popMatrix();
    }

    // ============================================================
    //  默认位置
    // ============================================================

    @Override
    protected float getDefaultX() {
        return UResolution.getScaledWidth() / 2f - width * getScale() / 2f;
    }

    @Override
    protected float getDefaultY() {
        return UResolution.getScaledHeight() - height * getScale() - 40f;
    }
}