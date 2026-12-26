package dev.elysia.client.module.impl.render.targethud;

import dev.elysia.client.module.impl.render.HUD;
import dev.elysia.client.nvg.NanoVGQueue;
import dev.elysia.client.nvg.render.RenderUtil;
import dev.elysia.client.util.render.ItemUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.*;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;

/**
 * Mode "Exhi" —— Index/Orbit Exhibition TargetHUD 的移植。
 *
 * <p>深色多层描边卡片 + 左侧 3D 模型 + 名字 + 分段血条（含吸收心/残影/刻度）
 * + "HP: x | Dist: y" + 底部装备图标与附魔标签。
 *
 * <p>渲染分层（关键：NanoVG 在帧末统一绘制，裸 GL 必须走 glAfter 才能盖在卡片之上）：
 * <ul>
 *   <li>NanoVG：五层描边卡片、名字、血条、HP/Dist —— 由 ModuleHud 自动缩放；</li>
 *   <li>GL 帧后（{@link NanoVGQueue#glAfter(Runnable)}）：3D 人物模型、
 *       装备/盔甲图标（{@link ItemUtil#draw}）、附魔标签 —— 手动按 HUD Scale 换算屏幕坐标。</li>
 * </ul>
 *
 * <p>坐标语义：draw(x, y) 的 (x, y) 是 HUD 逻辑框左上角（含 2.5 PAD），
 * 卡片内容原点在 (x+PAD, y+PAD+oy)，外层描边向外扩到内容框 ±2.5。
 */
public final class TargetHudExhi extends TargetHudStyle {

    private static final Minecraft mc = Minecraft.getMinecraft();

    /** 外层描边超出内容框的 2.5（Orbit 的 -2.5 / +2.5）。 */
    private static final float PAD = 2.5f;
    private static final float CARD_MIN_W = 120f;
    private static final float H = 40f;

    /** Orbit 字体换算成 NanoVG 字号；各元素纵向错开，互不重叠。 */
    private static final float NAME_SIZE = 11f;
    private static final float NAME_Y = 2f;
    private static final float HP_SIZE = 7f;
    private static final float HP_Y = 17.5f;
    private static final float TAG_SIZE = 6f;
    private static final float TAG_LINE = 6f;

    private static final float BAR_W = 60f;
    private static final float BAR_TOP = 13f;
    private static final float BAR_BOTTOM = 17f;

    /** 装备图标：本地起始 x = 20 + 16 + 2 = 38，逐格 16px，y=24，15px 大小。 */
    private static final float EQUIP_START_SPLIT = 20f;
    private static final float EQUIP_STEP = 16f;
    private static final float EQUIP_ITEM_Y = 24f;
    private static final float EQUIP_ICON_SIZE = 15f;

    /** 内容框宽度（随名字自适应，最小 120）。 */
    public float cardWidth() {
        String name = player != null ? player.getName() : "";
        float nameW = TargetHudUtil.textWidth(name, NAME_SIZE, TargetHudUtil.REGULAR);
        return Math.max(CARD_MIN_W, 40f + nameW);
    }

    @Override
    public void draw(float x, float y, boolean main) {
        float oy = offsetAnimation.get();
        if (oy <= -H - PAD * 2f) return;

        final float rw = cardWidth();
        final float cx = x + PAD;
        final float cy = y + PAD + oy;

        // 0) 主题毛玻璃底：Dark 10% 黑 / Light 10% 白 + blur（GL 队列先于 NVG 帧）
        blurBackground(cx - PAD, cy - PAD, rw + PAD * 2f, H + PAD * 2f, 0f, HUD.panelBg());

        // 1) NanoVG：五层描边卡片（底层，仅描边，不填充）
        drawBorders(cx, cy, rw);

        // 2) NanoVG：名字（本地 39,2 → bx+37）
        float bx = cx + 2f;
        String name = player != null ? player.getName() : "";
        float nameMax = rw - 39f - 4f;
        RenderUtil.drawString(
                TargetHudUtil.truncate(name, NAME_SIZE, TargetHudUtil.REGULAR, nameMax),
                bx + 37f, cy + NAME_Y, 0xFFFFFFFF, NAME_SIZE, TargetHudUtil.REGULAR, true);

        // 3) NanoVG：血条（边框 + 掉血残影 + 实心血量 + 吸收心 + 十分格刻度）
        drawHealthBar(bx, cy);

        // 4) NanoVG：HP / Dist（本地 39,17.5）
        if (player != null && mc.thePlayer != null) {
            String info = "HP: " + (int) player.getHealth()
                    + " | Dist: " + (int) mc.thePlayer.getDistanceToEntity(player);
            RenderUtil.drawString(info, bx + 37f, cy + HP_Y, 0xFFFFFFFF, HP_SIZE,
                    TargetHudUtil.REGULAR, true);
        }

        // 5) GL 帧后：3D 模型 + 装备图标（ItemUtil）+ 附魔标签，全部叠在卡片之上
        if (player != null) {
            final EntityLivingBase ent = player;
            final List<ItemStack> items = equipmentItems(ent);
            final float hudX = originX;
            final float hudY = originY;
            final float s = hudScale;
            final float contentX = cx;
            final float contentY = cy;

            NanoVGQueue.glAfter(() -> drawModelGl(ent, hudX, hudY, contentX, contentY, s));

            float split = EQUIP_START_SPLIT;
            for (ItemStack stack : items) {
                split += EQUIP_STEP;
                float localX = split + 2f;
                float px = hudX + (contentX + localX - hudX) * s;
                float py = hudY + (contentY + EQUIP_ITEM_Y - hudY) * s;
                ItemUtil.draw(stack, px, py, EQUIP_ICON_SIZE * s);
            }

            // 排在图标之后入队，保证附魔标签浮在图标之上
            NanoVGQueue.glAfter(() -> drawEnchantTagsGl(items, hudX, hudY, contentX, contentY, s));
        }
    }

    // ============================================================
    //  五层描边卡片（Orbit rectangleBordered × 5）
    // ============================================================

    private static void drawBorders(float cx, float cy, float rw) {
        // 填充层全部透明（底色统一由 blurBackground 的主题色层提供），只保留五层描边
        bordered(cx - 2.5f, cy - 2.5f, rw + 5f, H + 5f, 0.5f, 0, gray(10));
        bordered(cx - 1.5f, cy - 1.5f, rw + 3f, H + 3f, 1.5f, 0, gray(40));
        bordered(cx, cy, rw, H, 0.5f, 0, gray(60));
        bordered(cx + 2f, cy + 2f, 38f, H - 4f, 0.5f, 0, gray(10));
        bordered(cx +2.5f, cy + 2.5f, 37.5f, H - 5f, 0.5f, 0, gray(48));
    }

    /** 灰度颜色（Orbit Colors.getColor(brightness)）。 */
    private static int gray(int b) {
        b &= 0xFF;
        return 0xFF000000 | (b << 16) | (b << 8) | b;
    }

    /** 内部填充 + 四周描边（NVG 版 rectangleBordered）。 */
    private static void bordered(float x, float y, float w, float h,
                                 float thickness, int fill, int border) {
        if (w <= 0f || h <= 0f) return;
        if ((fill >>> 24) != 0) {
            RenderUtil.drawRect(x + thickness, y + thickness,
                    w - thickness * 2f, h - thickness * 2f, fill);
        }
        // 上 / 下 / 左 / 右
        RenderUtil.drawRect(x + thickness, y, w - thickness * 2f, thickness, border);
        RenderUtil.drawRect(x + thickness, y + h - thickness, w - thickness * 2f, thickness, border);
        RenderUtil.drawRect(x, y + thickness, thickness, h - thickness * 2f, border);
        RenderUtil.drawRect(x + w - thickness, y + thickness, thickness, h - thickness * 2f, border);
    }

    // ============================================================
    //  血条
    // ============================================================

    private void drawHealthBar(float bx, float cy) {
        if (player == null) return;

        float health = player.getHealth();
        float absorption = player.getAbsorptionAmount();
        float maxHealth = player.getMaxHealth();
        float progress = maxHealth + absorption > 0f ? health / (maxHealth + absorption) : 0f;
        float realHealthProgress = maxHealth > 0f ? health / maxHealth : 0f;
        int customColor = health >= 0f ? healthColor(realHealthProgress) : 0xFFFF0000;

        float barTop = cy + BAR_TOP;
        float barBottom = cy + BAR_BOTTOM;
        float barInnerY = barTop + 0.5f;
        float barH = barBottom - barTop - 1f;
        float healthLocation = BAR_W * progress;

        // 外框：透明内部 + 0.5px 黑色描边
        drawRectBorder(bx + 37f, barTop, bx + 39f + BAR_W, barBottom, 0.5f, 0xFF000000);

        // 掉血残影（customColor，alpha 35）
        float trailX = bx + 38f + healthLocation + 0.5f;
        float trailW = (bx + 38f + BAR_W + 0.5f) - trailX;
        if (trailW > 0f) {
            RenderUtil.drawRect(trailX, barInnerY, trailW, barH, (35 << 24) | (customColor & 0xFFFFFF));
        }

        // 当前血量（实心 customColor）
        float fillW = 1f + healthLocation;
        if (fillW > 0f) {
            RenderUtil.drawRect(bx + 37.5f, barInnerY, fillW, barH, customColor);
        }

        // 吸收心（琥珀色覆盖在残影段上）
        if (absorption > 0f && maxHealth + absorption > 0f) {
            float absorptionW = BAR_W * (absorption / (maxHealth + absorption));
            RenderUtil.drawRect(trailX, barInnerY, absorptionW, barH, 0x80FFAA00);
        }

        // 十分格刻度
        for (int i = 1; i < 10; i++) {
            float d = (BAR_W / 10f) * i;
            RenderUtil.drawRect(bx + 38f + d, barTop, 0.5f, barBottom - barTop, 0xFF000000);
        }
    }

    /** 矩形描边框（0.5px）。 */
    private static void drawRectBorder(float x, float y, float x1, float y1, float t, int color) {
        if (x1 < x) {
            float tmp = x;
            x = x1;
            x1 = tmp;
        }
        if (y1 < y) {
            float tmp = y;
            y = y1;
            y1 = tmp;
        }
        float innerW = x1 - x - 2f * t;
        float innerH = y1 - y - 2f * t;
        if (innerW > 0f) {
            RenderUtil.drawRect(x + t, y, innerW, t, color);
            RenderUtil.drawRect(x + t, y1 - t, innerW, t, color);
        }
        if (innerH > 0f) {
            RenderUtil.drawRect(x, y + t, t, innerH, color);
        }
        RenderUtil.drawRect(x1 - t, y, t, y1 - y, color);
    }

    /** 血条颜色：红→黄→绿（按真实血量比例）再 brighter()。 */
    private static int healthColor(float pct) {
        if (pct < 0f) pct = 0f;
        if (pct > 1f) pct = 1f;
        float r, g;
        if (pct < 0.5f) {
            float t = pct / 0.5f;
            r = 1f;
            g = t;
        } else {
            float t = (pct - 0.5f) / 0.5f;
            r = 1f - t;
            g = 1f;
        }
        java.awt.Color c = new java.awt.Color(r, g, 0f).brighter();
        return 0xFF000000 | (c.getRed() << 16) | (c.getGreen() << 8) | c.getBlue();
    }

    // ============================================================
    //  GL 帧后层：3D 模型 + 附魔标签
    // ============================================================

    /** 重建 GUI 2D 正交投影（glAfter 时投影已被 NanoVG 帧破坏）。 */
    private static ScaledResolution setupGuiProjection() {
        Minecraft mc = Minecraft.getMinecraft();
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
        return sr;
    }

    private static void restoreGuiProjection() {
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.popMatrix();
        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.popMatrix();
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.enableTexture2D();
        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    /** 3D 人物模型：裁剪在头像框 (3,3)-(37,37) 内，位于卡片之上。 */
    private static void drawModelGl(EntityLivingBase ent, float hudX, float hudY,
                                    float contentX, float contentY, float s) {
        ScaledResolution sr = setupGuiProjection();
        try {
            float baseX = hudX + (contentX - hudX) * s;
            float baseY = hudY + (contentY - hudY) * s;
            int factor = sr.getScaleFactor();
            float clipX = baseX + 3f * s;
            float clipY = baseY + 3f * s;
            float clipSize = 34f * s;
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            try {
                GL11.glScissor((int) (clipX * factor),
                        (int) ((sr.getScaledHeight() - (clipY + clipSize)) * factor),
                        (int) (clipSize * factor),
                        (int) (clipSize * factor));
                drawEntityModel(ent, baseX + 20f * s, baseY + 36f * s, s);
            } finally {
                GL11.glDisable(GL11.GL_SCISSOR_TEST);
            }
        } finally {
            restoreGuiProjection();
        }
    }

    /** Orbit TargetHUD.drawEntityOnScreen 的移植（调用方已把定位点换算到屏幕坐标）。 */
    private static void drawEntityModel(EntityLivingBase ent, float screenX, float screenY, float s) {
        GlStateManager.enableColorMaterial();
        GlStateManager.pushMatrix();
        GlStateManager.translate(screenX, screenY, 50.0F);
        GlStateManager.scale(s, s, 1.0F);

        float largestSize = Math.max(ent.height, ent.width);
        float relativeScale = Math.max(largestSize / 1.8F, 1);
        GlStateManager.scale(-16.0F / relativeScale, 16.0F / relativeScale, 16.0F / relativeScale);
        GlStateManager.rotate(180.0F, 0.0F, 0.0F, 1.0F);
        GlStateManager.rotate(135.0F, 0.0F, 1.0F, 0.0F);
        RenderHelper.enableStandardItemLighting();
        GlStateManager.rotate(-135.0F, 0.0F, 1.0F, 0.0F);
        GlStateManager.rotate(-((float) Math.atan(17 / 40.0F)) * 20.0F, 1.0F, 0.0F, 0.0F);

        RenderManager rm = Minecraft.getMinecraft().getRenderManager();
        rm.setPlayerViewY(180.0F);
        rm.setRenderShadow(false);
        rm.renderEntityWithPosYaw(ent, 0.0D, 0.0D, 0.0D, 0.0F, 1.0F);
        rm.setRenderShadow(true);

        GlStateManager.popMatrix();
        RenderHelper.disableStandardItemLighting();
        GlStateManager.disableRescaleNormal();
        GlStateManager.setActiveTexture(OpenGlHelper.lightmapTexUnit);
        GlStateManager.disableTexture2D();
        GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
        GlStateManager.enableTexture2D();
    }

    // ============================================================
    //  装备列表与附魔标签
    // ============================================================

    /** Orbit 顺序：靴子→护腿→胸甲→头盔 的倒序循环 3..0 + 主手物品。 */
    private static List<ItemStack> equipmentItems(EntityLivingBase ent) {
        List<ItemStack> items = new ArrayList<>();
        if (!(ent instanceof EntityPlayer)) return items;
        EntityPlayer p = (EntityPlayer) ent;
        for (int index = 3; index >= 0; --index) {
            ItemStack armor = p.inventory.armorInventory[index];
            if (armor != null) items.add(armor);
        }
        ItemStack held = p.getCurrentEquippedItem();
        if (held != null) items.add(held);
        return items;
    }

    /** 附魔标签用原版 GL 字体绘制，排在 ItemUtil 图标之后入队，浮在图标之上。 */
    private static void drawEnchantTagsGl(List<ItemStack> items, float hudX, float hudY,
                                          float contentX, float contentY, float s) {
        if (items.isEmpty()) return;
        Minecraft mc = Minecraft.getMinecraft();
        setupGuiProjection();
        try {
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            GlStateManager.enableAlpha();
            GlStateManager.alphaFunc(516, 0.1F);
            GlStateManager.enableTexture2D();

            float split = EQUIP_START_SPLIT;
            for (ItemStack stack : items) {
                split += EQUIP_STEP;
                float tx = hudX + (contentX + 2f + split - hudX) * s;
                float ty = hudY + (contentY + EQUIP_ITEM_Y - hudY) * s;
                ty = drawStackTags(mc, stack, tx, ty, s);
            }

            GlStateManager.disableAlpha();
            GlStateManager.disableBlend();
        } finally {
            restoreGuiProjection();
        }
    }

    private static float drawStackTags(Minecraft mc, ItemStack stack, float x, float y, float s) {
        Item item = stack.getItem();
        if (item instanceof ItemSword) {
            int sLevel = EnchantmentHelper.getEnchantmentLevel(Enchantment.sharpness.effectId, stack);
            int fLevel = EnchantmentHelper.getEnchantmentLevel(Enchantment.fireAspect.effectId, stack);
            int kLevel = EnchantmentHelper.getEnchantmentLevel(Enchantment.knockback.effectId, stack);
            int uLevel = EnchantmentHelper.getEnchantmentLevel(Enchantment.unbreaking.effectId, stack);
            if (sLevel > 0) { drawTagGl(mc, "S" + tagColor(sLevel) + sLevel, x, y, s); y += TAG_LINE * s; }
            if (fLevel > 0) { drawTagGl(mc, "F" + tagColor(fLevel) + fLevel, x, y, s); y += TAG_LINE * s; }
            if (kLevel > 0) { drawTagGl(mc, "K" + tagColor(kLevel) + kLevel, x, y, s); y += TAG_LINE * s; }
            if (uLevel > 0) { drawTagGl(mc, "U" + tagColor(uLevel) + uLevel, x, y, s); }
        } else if (item instanceof ItemArmor) {
            int pLevel = EnchantmentHelper.getEnchantmentLevel(Enchantment.protection.effectId, stack);
            int tLevel = EnchantmentHelper.getEnchantmentLevel(Enchantment.thorns.effectId, stack);
            int uLevel = EnchantmentHelper.getEnchantmentLevel(Enchantment.unbreaking.effectId, stack);
            if (pLevel > 0) { drawTagGl(mc, "P" + tagColor(pLevel) + pLevel, x, y, s); y += TAG_LINE * s; }
            if (tLevel > 0) { drawTagGl(mc, "T" + tagColor(tLevel) + tLevel, x, y, s); y += TAG_LINE * s; }
            if (uLevel > 0) { drawTagGl(mc, "U" + tagColor(uLevel) + uLevel, x, y, s); }
        } else if (item instanceof ItemBow) {
            int powLevel = EnchantmentHelper.getEnchantmentLevel(Enchantment.power.effectId, stack);
            int punLevel = EnchantmentHelper.getEnchantmentLevel(Enchantment.punch.effectId, stack);
            int fireLevel = EnchantmentHelper.getEnchantmentLevel(Enchantment.flame.effectId, stack);
            if (powLevel > 0) { drawTagGl(mc, "Pow" + tagColor(powLevel) + powLevel, x, y, s); y += TAG_LINE * s; }
            if (punLevel > 0) { drawTagGl(mc, "Pun" + tagColor(punLevel) + punLevel, x, y, s); y += TAG_LINE * s; }
            if (fireLevel > 0) { drawTagGl(mc, "F" + tagColor(fireLevel) + fireLevel, x, y, s); }
        } else if (stack.getRarity() == EnumRarity.EPIC) {
            drawTagGl(mc, "\2476\247lGod", x, y, s);
        }
        return y;
    }

    /** 附魔标签（y 为顶部，带阴影；原版字体 8px 缩到 6px）。 */
    private static void drawTagGl(Minecraft mc, String text, float x, float y, float s) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, 0f);
        float scale = (TAG_SIZE / 8f) * s;
        GlStateManager.scale(scale, scale, 1f);
        mc.fontRendererObj.drawStringWithShadow(text, 0f, 0f, 0xFFFFFF);
        GlStateManager.popMatrix();
    }

    /** Orbit ArmorStatus.getColor：附魔等级对应 § 颜色码。 */
    private static String tagColor(int level) {
        switch (level) {
            case 1:
                return "\247f";
            case 2:
                return "\247a";
            case 3:
                return "\2473";
            case 4:
                return "\2474";
            case 5:
                return "\2476";
            default:
                return "\247f";
        }
    }
}
