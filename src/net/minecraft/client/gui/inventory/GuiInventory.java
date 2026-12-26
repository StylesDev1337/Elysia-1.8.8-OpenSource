package net.minecraft.client.gui.inventory;

import dev.elysia.client.nvg.NanoVGQueue;
import dev.elysia.client.nvg.render.BlurRenderer;
import dev.elysia.client.nvg.render.RenderUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.achievement.GuiAchievements;
import net.minecraft.client.gui.achievement.GuiStats;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.InventoryEffectRenderer;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;

import java.io.IOException;

public class GuiInventory extends InventoryEffectRenderer {

    private float oldMouseX;
    private float oldMouseY;

    public GuiInventory(EntityPlayer player) {
        super(player.inventoryContainer);
        this.allowUserInput = true;
    }

    @Override
    public void updateScreen() {
        if (this.mc.playerController.isInCreativeMode()) {
            this.mc.displayGuiScreen(new GuiContainerCreative(this.mc.thePlayer));
        }
        this.updateActivePotionEffects();
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        if (this.mc.playerController.isInCreativeMode()) {
            this.mc.displayGuiScreen(new GuiContainerCreative(this.mc.thePlayer));
        } else {
            super.initGui();
        }
    }

    @Override
    protected void drawGuiContainerForegroundLayer(int mouseX, int mouseY) {
        // 标题改用 NanoVG 风格字（居中在面板顶部）
        String title = I18n.format("container.crafting");
    }

    /** 替换原版 ~78% 黑的全屏渐变：同步模糊世界 + 10% 黑，与通知/水印风格一致。 */
    @Override
    public void drawWorldBackground(int tint) {
        if (this.mc.theWorld != null) {
            if (BlurRenderer.isAvailable()) {
                BlurRenderer.render(0f, 0f, this.width, this.height, 0f);
            }
            // 同步 GL 绘制：避免排到 NanoVG 帧末后盖在物品/文字上
            this.drawGradientRect(0, 0, this.width, this.height, 0x1A000000, 0x1A000000);
        } else {
            this.drawBackground(tint);
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        super.drawScreen(mouseX, mouseY, partialTicks);
        this.oldMouseX = (float) mouseX;
        this.oldMouseY = (float) mouseY;
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partialTicks, int mouseX, int mouseY) {
        final int i = this.guiLeft;
        final int j = this.guiTop;
        final float radius = 8f;

        // 1) 面板：全屏已做模糊与 10% 黑，这里不再二次模糊；纯黑半透明底 + 细描边 + 黑色投影
        RenderUtil.drawDropShadow(i, j, this.xSize, this.ySize, 4f, 2f, radius, 0x66000000);
        RenderUtil.drawRoundedRect(i, j, this.xSize, this.ySize, radius, 0x99000000);
        RenderUtil.drawRoundedOutline(i, j, this.xSize, this.ySize, radius, 1f, 0, 0x33FFFFFF);

        // 3) 物品槽位底（9×4 主背包 + 1×9 快捷栏 + 合成/盔甲槽位置）
        drawSlotGrid(i, j);

        // 4) 立即 flush：让面板/槽位底先画完，再画 GL 的 3D 人物与物品 icon，
        //    否则帧末的 NanoVG 层会盖在贴图上，把原版物品与人物压灰。
        NanoVGQueue.flush();

        // 5) 3D 玩家预览（保留原版逻辑，画在面板中玩家框区域）
        GlStateManager.color(1f, 1f, 1f, 1f);
        drawEntityOnScreen(i + 51, j + 75, 30,
                (float) (i + 51) - this.oldMouseX,
                (float) (j + 75 - 50) - this.oldMouseY,
                this.mc.thePlayer);
    }

    /**
     * 画圆角槽位底。
     * 原版槽位坐标（相对面板）：
     *  - 合成槽： (98, 18) 4 格 18×18
     *  - 盔甲槽： (8, 8) (8, 26) (8, 44) (8, 62)
     *  - 主背包： (8 + 18*c, 84 + 18*r)  c=0..8, r=0..2  (27 格)
     *  - 快捷栏： (8 + 18*c, 142)        c=0..8         (9 格)
     */
    private void drawSlotGrid(int ox, int oy) {
        final float S = 18f;
        final float PAD = 1f;
        final int slotBg = 0x12000000;
        final int slotOutline = 0x20FFFFFF;

        // 主背包 3×9
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 9; c++) {
                drawSlot(ox + 8f + c * S, oy + 84f + r * S, S, PAD, slotBg, slotOutline);
            }
        }
        // 快捷栏 1×9
        for (int c = 0; c < 9; c++) {
            drawSlot(ox + 8f + c * S, oy + 142f, S, PAD, slotBg, slotOutline);
        }
        // 盔甲 4
        int[] armorY = {8, 26, 44, 62};
        for (int y : armorY) {
            drawSlot(ox + 8f, oy + y, S, PAD, slotBg, slotOutline);
        }
        // 合成 2×2
        for (int r = 0; r < 2; r++) {
            for (int c = 0; c < 2; c++) {
                drawSlot(ox + 98f + c * S, oy + 18f + r * S, S, PAD, slotBg, slotOutline);
            }
        }
        // 合成结果
        drawSlot(ox + 154f, oy + 28f, S, PAD, 0x14000000, 0x33FFFFFF);
    }

    private void drawSlot(float x, float y, float size, float pad, int bg, int outline) {
        RenderUtil.drawRoundedRect(x, y, size, size, 3f, bg);
        RenderUtil.drawRoundedOutline(x, y, size, size, 3f, 1f, 0, outline);
    }

    /**
     * 画 3D 玩家预览（原版 drawEntityOnScreen，保留不动）。
     */
    public static void drawEntityOnScreen(int posX, int posY, int scale,
                                          float mouseX, float mouseY, EntityLivingBase ent) {
        GlStateManager.enableColorMaterial();
        GlStateManager.pushMatrix();
        GlStateManager.translate((float) posX, (float) posY, 50.0F);
        GlStateManager.scale((float) (-scale), (float) scale, (float) scale);
        GlStateManager.rotate(180.0F, 0.0F, 0.0F, 1.0F);
        float f = ent.renderYawOffset;
        float f1 = ent.rotationYaw;
        float f2 = ent.rotationPitch;
        float f3 = ent.prevRotationYawHead;
        float f4 = ent.rotationYawHead;
        GlStateManager.rotate(135.0F, 0.0F, 1.0F, 0.0F);
        RenderHelper.enableStandardItemLighting();
        GlStateManager.rotate(-135.0F, 0.0F, 1.0F, 0.0F);
        GlStateManager.rotate(-((float) Math.atan((double) (mouseY / 40.0F))) * 20.0F, 1.0F, 0.0F, 0.0F);
        ent.renderYawOffset = (float) Math.atan((double) (mouseX / 40.0F)) * 20.0F;
        ent.rotationYaw = (float) Math.atan((double) (mouseX / 40.0F)) * 40.0F;
        ent.rotationPitch = -((float) Math.atan((double) (mouseY / 40.0F))) * 20.0F;
        ent.rotationYawHead = ent.rotationYaw;
        ent.prevRotationYawHead = ent.rotationYaw;
        GlStateManager.translate(0.0F, 0.0F, 0.0F);
        RenderManager rendermanager = Minecraft.getMinecraft().getRenderManager();
        rendermanager.setPlayerViewY(180.0F);
        rendermanager.setRenderShadow(false);
        rendermanager.renderEntityWithPosYaw(ent, 0.0D, 0.0D, 0.0D, 0.0F, 1.0F);
        rendermanager.setRenderShadow(true);
        ent.renderYawOffset = f;
        ent.rotationYaw = f1;
        ent.rotationPitch = f2;
        ent.prevRotationYawHead = f3;
        ent.rotationYawHead = f4;
        GlStateManager.popMatrix();
        RenderHelper.disableStandardItemLighting();
        GlStateManager.disableRescaleNormal();
        GlStateManager.setActiveTexture(OpenGlHelper.lightmapTexUnit);
        GlStateManager.disableTexture2D();
        GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        if (button.id == 0) {
            this.mc.displayGuiScreen(new GuiAchievements(this, this.mc.thePlayer.getStatFileWriter()));
        }
        if (button.id == 1) {
            this.mc.displayGuiScreen(new GuiStats(this, this.mc.thePlayer.getStatFileWriter()));
        }
    }
}