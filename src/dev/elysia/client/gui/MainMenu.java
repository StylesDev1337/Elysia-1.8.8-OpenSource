package dev.elysia.client.gui;

import dev.elysia.client.ElysiaClient;
import dev.elysia.client.nvg.render.RenderUtil;
import dev.elysia.client.util.client.Animation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.*;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ResourceLocation;
import org.apache.commons.io.Charsets;
import org.lwjgl.opengl.GL11;
import org.lwjgl.util.glu.Project;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Elysia 主菜单。
 *
 * 布局：整体水平、垂直居中。
 * 背景固定使用原版全景图（渲染到 256×256 再多次模糊），整体压暗保证文字可读。
 */
public class MainMenu extends GuiScreen {

    private static final ResourceLocation[] PANORAMA = new ResourceLocation[]{
            new ResourceLocation("textures/gui/title/background/panorama_0.png"),
            new ResourceLocation("textures/gui/title/background/panorama_1.png"),
            new ResourceLocation("textures/gui/title/background/panorama_2.png"),
            new ResourceLocation("textures/gui/title/background/panorama_3.png"),
            new ResourceLocation("textures/gui/title/background/panorama_4.png"),
            new ResourceLocation("textures/gui/title/background/panorama_5.png")
    };

    private static final ResourceLocation SPLASHES = new ResourceLocation("texts/splashes.txt");

    private static final int BTN_W = 220;
    private static final int BTN_H = 26;
    private static final int BTN_GAP = 8;
    private static final int LOGO_SIZE = 56;
    private static final int PANEL_PAD = 10;
    private static final int TITLE_GAP = 26;

    private static final int TEXT = 0xFFE8EAEE;
    private static final int TEXT_DIM = 0xFF9AA0AC;
    private static final int ACCENT = 0xFF4A90D9;

    private final Random random = new Random();

    private DynamicTexture viewportTexture;
    private ResourceLocation backgroundTexture;

    private int panoramaTimer;
    private String splashText = "Elysia!";
    private boolean splashLoaded;

    private final List<MenuItem> items = new ArrayList<>();

    // ============================================================
    //  生命周期
    // ============================================================

    @Override
    public void initGui() {
        items.clear();

        items.add(new MenuItem(I18n.format("menu.singleplayer"),
                () -> mc.displayGuiScreen(new GuiSelectWorld(this))));
        items.add(new MenuItem(I18n.format("menu.multiplayer"),
                () -> mc.displayGuiScreen(new dev.elysia.client.gui.ModernMultiplayer(this))));
        items.add(new MenuItem(I18n.format("menu.options"),
                () -> mc.displayGuiScreen(new GuiOptions(this, mc.gameSettings))));
        items.add(new MenuItem("Accounts",
                () -> mc.displayGuiScreen(new GuiAccounts(this))));
        items.add(new MenuItem("Music",
                () -> mc.displayGuiScreen(dev.elysia.client.music.MusicManager.INSTANCE.getScreen())));
        items.add(new MenuItem(I18n.format("options.language"),
                () -> mc.displayGuiScreen(new GuiLanguage(this, mc.gameSettings, mc.getLanguageManager()))));
        items.add(new MenuItem(I18n.format("menu.quit"),
                () -> mc.shutdown()));

        if (viewportTexture == null) {
            viewportTexture = new DynamicTexture(256, 256);
            backgroundTexture = mc.getTextureManager()
                    .getDynamicTextureLocation("background", viewportTexture);
        }
        ElysiaClient.INSTANCE.wallpaperEngine.shuffle();

        if (!splashLoaded) {
            loadSplash();
            splashLoaded = true;
        }
    }

    private void loadSplash() {
        splashText = "Elysia!";
        if (mc.getResourceManager() == null) return;

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                mc.getResourceManager().getResource(SPLASHES).getInputStream(), Charsets.UTF_8))) {
            List<String> lines = new ArrayList<>();
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (!line.isEmpty()) lines.add(line);
            }
            if (!lines.isEmpty()) splashText = lines.get(random.nextInt(lines.size()));
        } catch (Exception ignored) {
            // 资源缺失时保留默认文案
        }
    }

    @Override
    public void updateScreen() {
        ++panoramaTimer;
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        // 主菜单里 ESC 不做任何事（与原版一致）
    }

    // ============================================================
    //  布局（垂直居中，矮窗口紧凑）
    // ============================================================

    private static final class Metrics {
        int logoSize;
        int titleBlock;   // logo + 标题 + splash 的总高
        int btnH;
        int gap;
        int panelPad;
        int titleGap;

        int buttonsHeight(int n) {
            return n * btnH + (n - 1) * gap;
        }

        int totalHeight(int n) {
            return titleBlock + titleGap + panelPad * 2 + buttonsHeight(n);
        }

        int itemY(int index) {
            return index * (btnH + gap);
        }
    }

    private Metrics metrics() {
        Metrics m = new Metrics();
        boolean compact = height < 320;

        m.logoSize = compact ? 36 : LOGO_SIZE;
        m.btnH = compact ? 20 : BTN_H;
        m.gap = compact ? 5 : BTN_GAP;
        m.panelPad = compact ? 7 : PANEL_PAD;
        m.titleGap = compact ? 16 : TITLE_GAP;
        m.titleBlock = m.logoSize + (compact ? 18 : 24); // logo + 标题行

        int n = items.size();
        int available = height - (compact ? 24 : 40);
        while (m.totalHeight(n) > available && m.btnH > 14) {
            m.btnH--;
            if (m.gap > 3) m.gap--;
        }
        return m;
    }

    /** 按钮组左上角 X（整块居中）。 */
    private int panelX(Metrics m) {
        return (width - (BTN_W + m.panelPad * 2)) / 2;
    }

    /** 按钮组第一行的 Y（整体居中后，按钮组顶部）。 */
    private int panelY(Metrics m) {
        int total = m.totalHeight(items.size());
        int top = (height - total) / 2;
        return top + m.titleBlock + m.titleGap;
    }

    /** 单个按钮的命中矩形。 */
    private boolean isOver(int mouseX, int mouseY, int index) {
        Metrics m = metrics();
        int x = panelX(m) + m.panelPad;
        int y = panelY(m) + m.panelPad + m.itemY(index);
        return mouseX >= x && mouseX <= x + BTN_W && mouseY >= y && mouseY <= y + m.btnH;
    }

    // ============================================================
    //  绘制
    // ============================================================

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        // 强制渲染原版全景图背景
        GlStateManager.disableAlpha();
        ElysiaClient.INSTANCE.wallpaperEngine.render(this.width, this.height);
        GlStateManager.enableAlpha();

        // 整体压暗，保证文字可读
        RenderUtil.drawRect(0, 0, width, height, 0x5A000000);

        Metrics m = metrics();
        drawBrand(m);
        drawMenu(m, mouseX, mouseY);
    }

    private void drawBrand(Metrics m) {
        int total = m.totalHeight(items.size());
        int top = (height - total) / 2;

        int logoX = (width - m.logoSize) / 2;
        String title = "Elysia";
        float titleCenterY = top + m.logoSize + (m.logoSize > 40 ? 18 : 14);

        // 使用 NanoVG 获取文字宽度
        float titleW = RenderUtil.getStringWidth(title, 28f, RenderUtil.FONT_SEMIBOLD);
        float titleX = (width - titleW) / 2f;

        // 绘制 SVG Logo
        RenderUtil.drawSvg("newlogo.svg",titleX, titleCenterY - (RenderUtil.getStringHeight(28f) / 2f) - 13f, m.logoSize, m.logoSize, 0xFFFFFFFF);

        // 绘制主标题
//        RenderUtil.drawString(title, titleX, titleCenterY - (RenderUtil.getStringHeight(28f) / 2f),
//                0xFFFFFFFF, 28f, RenderUtil.FONT_SEMIBOLD, true);

        // splash：在标题右侧，轻微上下浮动
        float bob = MathHelper.sin((Minecraft.getSystemTime() % 2400L) / 2400f
                * (float) Math.PI * 2f) * 2.2f;
        float sx = titleX + titleW + 12;
        RenderUtil.drawString(splashText, sx, titleCenterY - (RenderUtil.getStringHeight(11f) / 2f) + bob,
                ACCENT, 11f, RenderUtil.FONT_REGULAR, true);
    }

    private void drawMenu(Metrics m, int mouseX, int mouseY) {
        if (items.isEmpty()) return;

        int px = panelX(m);
        int py = panelY(m);
        int pw = BTN_W + m.panelPad * 2;
        int ph = m.panelPad * 2 + m.buttonsHeight(items.size());

        // 整块菜单区：圆角 + 模糊 + 半透明底
        RenderUtil.drawRoundedRectWithBlur(px, py, pw, ph, 12,
                RenderUtil.withAlpha(0x80101018, 1f));

        int rowX = px + m.panelPad;
        int rowTop = py + m.panelPad;

        for (int i = 0; i < items.size(); i++) {
            MenuItem item = items.get(i);
            boolean hovered = isOver(mouseX, mouseY, i);

            item.hover.setTarget(hovered ? 1f : 0f);
            item.hover.update();
            float t = Animation.easeOutCubic(item.hover.get());

            int rowY = rowTop + m.itemY(i);
            int h = m.btnH;

            if (t > 0.01f) {
                RenderUtil.drawRoundedRect(rowX, rowY, BTN_W, h, 6,
                        RenderUtil.withAlpha(0x22FFFFFF, t));
                RenderUtil.drawRoundedRect(rowX + 4, rowY + (h - (h - 10) * t) / 2f,
                        2.5f, (h - 10) * t, 1.25f,
                        RenderUtil.withAlpha(ACCENT, 0.5f + 0.5f * t));
            }

            int color = RenderUtil.interpolateColor(TEXT_DIM, 0xFFFFFFFF, t);

            // 使用 NanoVG 绘制文字，垂直居中
            float textHeight = RenderUtil.getStringHeight(13f);
            RenderUtil.drawString(item.label, rowX + 16, rowY + (h - textHeight) / 2f,
                    color, 13f, RenderUtil.FONT_REGULAR, false);

            if (t > 0.05f) {
                String arrow = ">";
                float arrowW = RenderUtil.getStringWidth(arrow, 13f);
                RenderUtil.drawString(arrow,
                        rowX + BTN_W - 12 - arrowW,
                        rowY + (h - textHeight) / 2f,
                        RenderUtil.withAlpha(ACCENT, t), 13f, RenderUtil.FONT_REGULAR, false);
            }
        }
    }

    // ============================================================
    //  输入
    // ============================================================

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        if (mouseButton != 0) return;

        for (int i = 0; i < items.size(); i++) {
            if (!isOver(mouseX, mouseY, i)) continue;
            mc.getSoundHandler().playSound(
                    PositionedSoundRecord.create(new ResourceLocation("gui.button.press"), 1.0F));
            items.get(i).action.run();
            return;
        }
    }

    // ============================================================
    //  全景背景（原版渲染方式：256×256 渲染 + 多次模糊）
    // ============================================================

    private void renderSkybox(int mouseX, int mouseY, float partialTicks) {
        mc.getFramebuffer().unbindFramebuffer();
        GlStateManager.viewport(0, 0, 256, 256);
        drawPanorama(mouseX, mouseY, partialTicks);
        for (int i = 0; i < 7; i++) rotateAndBlurSkybox(partialTicks);
        mc.getFramebuffer().bindFramebuffer(true);
        GlStateManager.viewport(0, 0, mc.displayWidth, mc.displayHeight);

        float f = width > height ? 120.0F / (float) width : 120.0F / (float) height;
        float f1 = (float) height * f / 256.0F;
        float f2 = (float) width * f / 256.0F;

        Tessellator tessellator = Tessellator.getInstance();
        WorldRenderer renderer = tessellator.getWorldRenderer();
        renderer.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);
        renderer.pos(0.0D, height, zLevel).tex(0.5F - f1, 0.5F + f2).color(1f, 1f, 1f, 1f).endVertex();
        renderer.pos(width, height, zLevel).tex(0.5F - f1, 0.5F - f2).color(1f, 1f, 1f, 1f).endVertex();
        renderer.pos(width, 0.0D, zLevel).tex(0.5F + f1, 0.5F - f2).color(1f, 1f, 1f, 1f).endVertex();
        renderer.pos(0.0D, 0.0D, zLevel).tex(0.5F + f1, 0.5F + f2).color(1f, 1f, 1f, 1f).endVertex();
        tessellator.draw();
    }

    private void drawPanorama(int mouseX, int mouseY, float partialTicks) {
        Tessellator tessellator = Tessellator.getInstance();
        WorldRenderer renderer = tessellator.getWorldRenderer();
        GlStateManager.matrixMode(5889);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        Project.gluPerspective(120.0F, 1.0F, 0.05F, 10.0F);
        GlStateManager.matrixMode(5888);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        GlStateManager.color(1f, 1f, 1f, 1f);
        GlStateManager.rotate(180.0F, 1.0F, 0.0F, 0.0F);
        GlStateManager.rotate(90.0F, 0.0F, 0.0F, 1.0F);
        GlStateManager.enableBlend();
        GlStateManager.disableAlpha();
        GlStateManager.disableCull();
        GlStateManager.depthMask(false);
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);

        for (int j = 0; j < 64; ++j) {
            GlStateManager.pushMatrix();
            float f = ((float) (j % 8) / 8.0F - 0.5F) / 64.0F;
            float f1 = ((float) (j / 8) / 8.0F - 0.5F) / 64.0F;
            GlStateManager.translate(f, f1, 0.0F);
            GlStateManager.rotate(MathHelper.sin(((float) panoramaTimer + partialTicks) / 400.0F)
                    * 25.0F + 20.0F, 1.0F, 0.0F, 0.0F);
            GlStateManager.rotate(-((float) panoramaTimer + partialTicks) * 0.1F, 0.0F, 1.0F, 0.0F);

            for (int k = 0; k < 6; ++k) {
                GlStateManager.pushMatrix();

                if (k == 1) GlStateManager.rotate(90.0F, 0.0F, 1.0F, 0.0F);
                if (k == 2) GlStateManager.rotate(180.0F, 0.0F, 1.0F, 0.0F);
                if (k == 3) GlStateManager.rotate(-90.0F, 0.0F, 1.0F, 0.0F);
                if (k == 4) GlStateManager.rotate(90.0F, 1.0F, 0.0F, 0.0F);
                if (k == 5) GlStateManager.rotate(-90.0F, 1.0F, 0.0F, 0.0F);

                mc.getTextureManager().bindTexture(PANORAMA[k]);
                renderer.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);
                int alpha = 255 / (j + 1);
                renderer.pos(-1.0D, -1.0D, 1.0D).tex(0.0D, 0.0D).color(255, 255, 255, alpha).endVertex();
                renderer.pos(1.0D, -1.0D, 1.0D).tex(1.0D, 0.0D).color(255, 255, 255, alpha).endVertex();
                renderer.pos(1.0D, 1.0D, 1.0D).tex(1.0D, 1.0D).color(255, 255, 255, alpha).endVertex();
                renderer.pos(-1.0D, 1.0D, 1.0D).tex(0.0D, 1.0D).color(255, 255, 255, alpha).endVertex();
                tessellator.draw();
                GlStateManager.popMatrix();
            }

            GlStateManager.popMatrix();
            GlStateManager.colorMask(true, true, true, false);
        }

        renderer.setTranslation(0.0D, 0.0D, 0.0D);
        GlStateManager.colorMask(true, true, true, true);
        GlStateManager.matrixMode(5889);
        GlStateManager.popMatrix();
        GlStateManager.matrixMode(5888);
        GlStateManager.popMatrix();
        GlStateManager.depthMask(true);
        GlStateManager.enableCull();
        GlStateManager.enableDepth();
    }

    private void rotateAndBlurSkybox(float partialTicks) {
        mc.getTextureManager().bindTexture(backgroundTexture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, 256, 256);

        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.colorMask(true, true, true, false);

        Tessellator tessellator = Tessellator.getInstance();
        WorldRenderer renderer = tessellator.getWorldRenderer();
        renderer.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);
        GlStateManager.disableAlpha();

        for (int j = 0; j < 3; ++j) {
            float f = 1.0F / (float) (j + 1);
            float f1 = (float) (j - 1) / 256.0F;
            renderer.pos(width, height, zLevel).tex(0.0F + f1, 1.0D).color(1f, 1f, 1f, f).endVertex();
            renderer.pos(width, 0.0D, zLevel).tex(1.0F + f1, 1.0D).color(1f, 1f, 1f, f).endVertex();
            renderer.pos(0.0D, 0.0D, zLevel).tex(1.0F + f1, 0.0D).color(1f, 1f, 1f, f).endVertex();
            renderer.pos(0.0D, height, zLevel).tex(0.0F + f1, 0.0D).color(1f, 1f, 1f, f).endVertex();
        }

        tessellator.draw();
        GlStateManager.enableAlpha();
        GlStateManager.colorMask(true, true, true, true);
    }

    // ============================================================
    //  菜单项
    // ============================================================

    private static final class MenuItem {
        final String label;
        final Runnable action;
        final Animation hover = new Animation(0f, 18f);

        MenuItem(String label, Runnable action) {
            this.label = label;
            this.action = action;
        }
    }
}