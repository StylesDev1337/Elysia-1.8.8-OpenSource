package dev.elysia.client.gui;

import com.google.common.base.Charsets;
import dev.elysia.client.ElysiaClient;
import dev.elysia.client.nvg.NanoVGQueue;
import dev.elysia.client.nvg.font.Fonts;
import dev.elysia.client.nvg.render.BlurRenderer;
import dev.elysia.client.nvg.render.RenderUtil;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufInputStream;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.base64.Base64;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.multiplayer.GuiConnecting;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.network.LanServerDetector;
import net.minecraft.client.network.OldServerPinger;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ResourceLocation;
import org.apache.commons.lang3.Validate;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;
import org.lwjgl.util.glu.Project;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public class ModernMultiplayer extends GuiScreen implements GuiYesNoCallback {

    private static final ResourceLocation[] PANORAMA = new ResourceLocation[]{
            new ResourceLocation("textures/gui/title/background/panorama_0.png"),
            new ResourceLocation("textures/gui/title/background/panorama_1.png"),
            new ResourceLocation("textures/gui/title/background/panorama_2.png"),
            new ResourceLocation("textures/gui/title/background/panorama_3.png"),
            new ResourceLocation("textures/gui/title/background/panorama_4.png"),
            new ResourceLocation("textures/gui/title/background/panorama_5.png")
    };
    private DynamicTexture viewportTexture;

    private final GuiScreen parentScreen;
    private final OldServerPinger oldServerPinger = new OldServerPinger();
    private ServerList savedServerList;
    private LanServerDetector.LanServerList lanServerList;
    private LanServerDetector.ThreadLanServerFind lanServerDetector;
    private boolean initialized;
    private int panoramaTimer;

    private final List<Row> rows = new ArrayList<>();
    private int selected = -1;
    private float scrollOffset = 0f, scrollTarget = 0f;
    private boolean deletingServer, addingServer, editingServer, directConnect;
    private ServerData selectedServer;
    private String hoveringText = null;

    // 图标缓存：serverIP → DynamicTexture
    private final Map<String, DynamicTexture> iconTextures = new HashMap<>();
    private final Map<String, String> iconBase64 = new HashMap<>();
    private final Map<String, Long> pingStart = new HashMap<>();
    private final ThreadPoolExecutor pinger = new ScheduledThreadPoolExecutor(5);

    // 布局
    private float panelX, panelY, panelW, panelH;
    private static final float ROW_H = 44f;
    private static final float ROW_GAP = 4f;
    private static final float HEADER_H = 40f;
    private static final float FOOTER_H = 48f;
    private static final float ICON_SIZE = 32f;
    private static final float ICON_PAD = 8f;

    // 与 CustomMainMenu 一致的黑白灰体系：#202020 底板 + 白色悬停雾感，无描边
    private static final int COL_BG = 0x7A202020;
    private static final int COL_ROW = 0x4D181818;        // 原 0x66
    private static final int COL_ROW_HOVER = 0x1AFFFFFF;  // 原 0x1F
    private static final int COL_ROW_SELECTED = 0x2EFFFFFF; // 原 0x3D
    private static final int COL_TEXT = 0xFFFFFFFF;
    private static final int COL_TEXT_DIM = 0xFF9A9A9A;
    private static final int COL_TEXT_MOTD = 0xFFB4B4B4;
    private static final int ACCENT = 0xFFE0E0E0;
    private static final int SHADOW = 0x6E000000;

    // hover 动画（索引：0 Select 1 Direct 2 Add 3 Edit 4 Delete 5 Refresh 6 Cancel）
    private final float[] buttonHover = new float[7];
    private final Map<Integer, Float> rowHover = new HashMap<>();

    private long openTime;

    public ModernMultiplayer(GuiScreen parent) {
        this.parentScreen = parent;
    }

    // ============================================================
    //  生命周期
    // ============================================================

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        if (!initialized) {
            initialized = true;
            savedServerList = new ServerList(mc);
            savedServerList.loadServerList();
            lanServerList = new LanServerDetector.LanServerList();
            try {
                lanServerDetector = new LanServerDetector.ThreadLanServerFind(lanServerList);
                lanServerDetector.start();
            } catch (Exception ignored) {}
        }

        if (viewportTexture == null) {
            viewportTexture = new DynamicTexture(256, 256);
            backgroundTexture = mc.getTextureManager()
                    .getDynamicTextureLocation("background", viewportTexture);
        }

        openTime = System.currentTimeMillis();
        ElysiaClient.INSTANCE.wallpaperEngine.shuffle();
        layout();
        rebuildRows();
    }

    private void layout() {
        panelW = Math.min(760f, width - 40f);
        panelH = Math.min(540f, height - 40f);
        panelX = (width - panelW) / 2f;
        panelY = (height - panelH) / 2f;
    }

    private void rebuildRows() {
        rows.clear();
        int n = savedServerList.countServers();
        for (int i = 0; i < n; i++) {
            rows.add(Row.normal(i, savedServerList.getServerData(i)));
        }
        if (lanServerList != null) {
            for (LanServerDetector.LanServer lan : lanServerList.getLanServers()) {
                rows.add(Row.lan(lan));
            }
        }
        // 触发 ping + 图标
        for (Row row : rows) {
            if (row.kind == Row.NORMAL) {
                ensurePing(row.data);
                ensureIcon(row.data);
            }
        }
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        oldServerPinger.pingPendingNetworks();
        panoramaTimer++;
        if (lanServerList != null && lanServerList.getWasUpdated()) {
            lanServerList.setWasNotUpdated();
            rebuildRows();
        }
        scrollOffset += (scrollTarget - scrollOffset) * 0.25f;
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        if (lanServerDetector != null) {
            lanServerDetector.interrupt();
            lanServerDetector = null;
        }
        oldServerPinger.clearPendingNetworks();
    }

    // ============================================================
    //  Ping / 图标
    // ============================================================

    private void ensurePing(ServerData data) {
        if (data.field_78841_f) return; // already pinged
        data.field_78841_f = true;
        data.pingToServer = -2L;
        data.serverMOTD = "";
        data.populationInfo = "";
        pinger.submit(() -> {
            try {
                oldServerPinger.ping(data);
            } catch (UnknownHostException e) {
                data.pingToServer = -1L;
                data.serverMOTD = EnumChatFormatting.DARK_RED + "Can't resolve hostname";
            } catch (Exception e) {
                data.pingToServer = -1L;
                data.serverMOTD = EnumChatFormatting.DARK_RED + "Can't connect to server.";
            }
        });
    }

    private void ensureIcon(ServerData data) {
        String b64 = data.getBase64EncodedIconData();
        String old = iconBase64.get(data.serverIP);
        if (b64 == null) {
            if (old != null) {
                iconBase64.remove(data.serverIP);
                iconTextures.remove(data.serverIP);
            }
            return;
        }
        if (b64.equals(old)) return;
        iconBase64.put(data.serverIP, b64);
        decodeIcon(data.serverIP, b64);
    }

    private void decodeIcon(String key, String base64) {
        ByteBuf buf = Unpooled.copiedBuffer(base64, Charsets.UTF_8);
        ByteBuf decoded = Base64.decode(buf);
        BufferedImage img;
        try {
            img = TextureUtil.readBufferedImage(new ByteBufInputStream(decoded));
            Validate.validState(img.getWidth() == 64, "Must be 64 pixels wide");
            Validate.validState(img.getHeight() == 64, "Must be 64 pixels high");
        } catch (Throwable t) {
            decoded.release();
            buf.release();
            return;
        }
        decoded.release();
        buf.release();

        DynamicTexture tex = new DynamicTexture(img.getWidth(), img.getHeight());
        img.getRGB(0, 0, img.getWidth(), img.getHeight(), tex.getTextureData(), 0, img.getWidth());
        tex.updateDynamicTexture();
        ResourceLocation rl = new ResourceLocation("servers/" + key + "/icon");
        mc.getTextureManager().loadTexture(rl, tex);
        iconTextures.put(key, tex);
    }

    // ============================================================
    //  点击 / 交互
    // ============================================================

    private boolean clickedRecently = false;
    private long lastClickTime = 0L;

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        if (mouseButton != 0) return;

        if (hitButton(mouseX, mouseY, btnSelect())) { onSelect(); return; }
        if (hitButton(mouseX, mouseY, btnDirect())) { onDirect(); return; }
        if (hitButton(mouseX, mouseY, btnAdd())) { onAdd(); return; }
        if (hitButton(mouseX, mouseY, btnEdit())) { onEdit(); return; }
        if (hitButton(mouseX, mouseY, btnDelete())) { onDelete(); return; }
        if (hitButton(mouseX, mouseY, btnRefresh())) { onRefresh(); return; }
        if (hitButton(mouseX, mouseY, btnCancel())) { onCancel(); return; }

        int idx = hitRow(mouseX, mouseY);
        if (idx >= 0) {
            selected = idx;
            long now = Minecraft.getSystemTime();
            if (clickedRecently && now - lastClickTime < 250L) {
                onSelect();
                clickedRecently = false;
            } else {
                clickedRecently = true;
                lastClickTime = now;
            }
        } else {
            selected = -1;
        }
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int dwheel = Mouse.getEventDWheel();
        if (dwheel != 0) {
            scrollTarget -= dwheel * 24f;
            float maxScroll = Math.max(0f, rows.size() * (ROW_H + ROW_GAP) - (panelH - HEADER_H - FOOTER_H));
            scrollTarget = Math.max(0f, Math.min(scrollTarget, maxScroll));
        }
    }

    private int hitRow(int mx, int my) {
        float listX = panelX + 8f;
        float listY = panelY + HEADER_H;
        float listW = panelW - 16f;
        float listH = panelH - HEADER_H - FOOTER_H;
        if (mx < listX || mx > listX + listW || my < listY || my > listY + listH) return -1;
        float relY = my - listY + scrollOffset;
        int idx = (int) (relY / (ROW_H + ROW_GAP));
        if (idx < 0 || idx >= rows.size()) return -1;
        float within = relY - idx * (ROW_H + ROW_GAP);
        if (within > ROW_H) return -1;
        return idx;
    }

    // 按钮矩形
    private float[] btnSelect() { return new float[]{panelX + 12f, panelY + panelH - FOOTER_H + 8f, 100f, 32f}; }
    private float[] btnDirect() { return new float[]{panelX + 120f, panelY + panelH - FOOTER_H + 8f, 100f, 32f}; }
    private float[] btnAdd()    { return new float[]{panelX + 228f, panelY + panelH - FOOTER_H + 8f, 100f, 32f}; }
    private float[] btnEdit()   { return new float[]{panelX + panelW - 12f - 100f, panelY + panelH - FOOTER_H + 8f, 100f, 32f}; }
    private float[] btnDelete() { return new float[]{panelX + panelW - 12f - 204f, panelY + panelH - FOOTER_H + 8f, 100f, 32f}; }
    private float[] btnRefresh(){ return new float[]{panelX + panelW - 12f - 100f, panelY + panelH - FOOTER_H - 32f, 100f, 28f}; }
    private float[] btnCancel() { return new float[]{panelX + 12f, panelY + panelH - FOOTER_H - 32f, 100f, 28f}; }

    private boolean hitButton(int mx, int my, float[] r) {
        return mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3];
    }

    private void onSelect() {
        if (selected < 0 || selected >= rows.size()) return;
        Row row = rows.get(selected);
        if (row.kind == Row.NORMAL) connectToServer(row.data);
        else if (row.kind == Row.LAN) connectToServer(new ServerData(row.lan.getServerMotd(), row.lan.getServerIpPort(), true));
    }

    private void connectToServer(ServerData data) {
        mc.displayGuiScreen(new GuiConnecting(this, mc, data));
    }

    private void onDirect() {
        directConnect = true;
        selectedServer = new ServerData(I18n.format("selectServer.defaultName"), "", false);
        mc.displayGuiScreen(new GuiScreenServerList(this, selectedServer));
    }

    private void onAdd() {
        addingServer = true;
        selectedServer = new ServerData(I18n.format("selectServer.defaultName"), "", false);
        mc.displayGuiScreen(new GuiScreenAddServer(this, selectedServer));
    }

    private void onEdit() {
        if (selected < 0 || selected >= rows.size()) return;
        Row row = rows.get(selected);
        if (row.kind != Row.NORMAL) return;
        editingServer = true;
        selectedServer = new ServerData(row.data.serverName, row.data.serverIP, false);
        selectedServer.copyFrom(row.data);
        mc.displayGuiScreen(new GuiScreenAddServer(this, selectedServer));
    }

    private void onDelete() {
        if (selected < 0 || selected >= rows.size()) return;
        Row row = rows.get(selected);
        if (row.kind != Row.NORMAL) return;
        deletingServer = true;
        String s4 = row.data.serverName;
        if (s4 != null) {
            String s = I18n.format("selectServer.deleteQuestion");
            String s1 = "'" + s4 + "' " + I18n.format("selectServer.deleteWarning");
            String s2 = I18n.format("selectServer.deleteButton");
            String s3 = I18n.format("gui.cancel");
            GuiYesNo guiyesno = new GuiYesNo(this, s, s1, s2, s3, selected);
            mc.displayGuiScreen(guiyesno);
        }
    }

    private void onRefresh() {
        mc.displayGuiScreen(new ModernMultiplayer(parentScreen));
    }

    private void onCancel() {
        mc.displayGuiScreen(parentScreen);
    }

    @Override
    public void confirmClicked(boolean result, int id) {
        if (deletingServer) {
            deletingServer = false;
            if (result && selected >= 0 && selected < rows.size()) {
                Row row = rows.get(selected);
                if (row.kind == Row.NORMAL) {
                    savedServerList.removeServerData(row.index);
                    savedServerList.saveServerList();
                    selected = -1;
                    rebuildRows();
                }
            }
            mc.displayGuiScreen(this);
        } else if (directConnect) {
            directConnect = false;
            if (result) connectToServer(selectedServer);
            else mc.displayGuiScreen(this);
        } else if (addingServer) {
            addingServer = false;
            if (result) {
                savedServerList.addServerData(selectedServer);
                savedServerList.saveServerList();
                selected = -1;
                rebuildRows();
            }
            mc.displayGuiScreen(this);
        } else if (editingServer) {
            editingServer = false;
            if (result && selected >= 0 && selected < rows.size()) {
                Row row = rows.get(selected);
                if (row.kind == Row.NORMAL) {
                    row.data.serverName = selectedServer.serverName;
                    row.data.serverIP = selectedServer.serverIP;
                    row.data.copyFrom(selectedServer);
                    savedServerList.saveServerList();
                    rebuildRows();
                }
            }
            mc.displayGuiScreen(this);
        }
    }

    // ============================================================
    //  绘制
    // ============================================================

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        hoveringText = null;

        // 壁纸 + 全屏柔化（与 CustomMainMenu 一致：GL 任务在 NanoVG 帧前执行）
        ElysiaClient.INSTANCE.wallpaperEngine.render(this.width, this.height);
        if (BlurRenderer.isAvailable()) {
            final float w = width, h = height;
            NanoVGQueue.gl(() -> BlurRenderer.render(0f, 0f, w, h, 0f));
        }

        // 不做全屏压暗，与 CustomMainMenu 一致，直接透出壁纸
        // 面板：柔和投影 + 半透明 #202020 底板，无描边
        RenderUtil.drawDropShadow(panelX, panelY, panelW, panelH, 14f, 2f, 6f, SHADOW);
        RenderUtil.drawRoundedRectWithBlur(panelX, panelY, panelW, panelH, 6f, COL_BG);

        // 标题：左侧强调竖条 + 服务器数量角标
        String title = I18n.format("multiplayer.title");
        RenderUtil.drawRoundedRect(panelX + 18f, panelY + 12f, 3f, 16f, 1.5f, ACCENT);
        RenderUtil.drawString(title, panelX + 28f, panelY + 10f,
                0xFFFFFFFF, 16f, RenderUtil.FONT_SEMIBOLD, false);
        String count = rows.size() + (rows.size() == 1 ? " server" : " servers");
        float countW = RenderUtil.getStringWidth(count, 10f, RenderUtil.FONT_REGULAR);
        RenderUtil.drawString(count, panelX + panelW - 18f - countW, panelY + 14f,
                COL_TEXT_DIM, 10f, RenderUtil.FONT_REGULAR, false);
        RenderUtil.drawRect(panelX + 12f, panelY + HEADER_H - 1f, panelW - 24f, 1f, 0x14FFFFFF);

        // 列表
        drawList(mouseX, mouseY);

        // 按钮
        drawButton(btnSelect(), I18n.format("selectServer.select"), mouseX, mouseY, selected >= 0, 0);
        drawButton(btnDirect(), I18n.format("selectServer.direct"), mouseX, mouseY, true, 1);
        drawButton(btnAdd(), I18n.format("selectServer.add"), mouseX, mouseY, true, 2);
        drawButton(btnEdit(), I18n.format("selectServer.edit"), mouseX, mouseY, canEdit(), 3);
        drawButton(btnDelete(), I18n.format("selectServer.delete"), mouseX, mouseY, canEdit(), 4);
        drawButton(btnRefresh(), I18n.format("selectServer.refresh"), mouseX, mouseY, true, 5);
        drawButton(btnCancel(), I18n.format("gui.cancel"), mouseX, mouseY, true, 6);

        if (hoveringText != null) {
            float tw = RenderUtil.getStringWidth(hoveringText, 10f, RenderUtil.FONT_REGULAR);
            RenderUtil.drawRoundedRect(mouseX + 6f, mouseY + 6f, tw + 12f, 20f, 4f, 0x88000000);
            RenderUtil.drawString(hoveringText, mouseX + 12f, mouseY + 10f, 0xFFFFFFFF, 10f, RenderUtil.FONT_REGULAR, false);
        }
    }

    private boolean canEdit() {
        if (selected < 0 || selected >= rows.size()) return false;
        return rows.get(selected).kind == Row.NORMAL;
    }

    private void drawList(int mouseX, int mouseY) {
        float listX = panelX + 8f;
        float listY = panelY + HEADER_H;
        float listW = panelW - 16f;
        float listH = panelH - HEADER_H - FOOTER_H;

        RenderUtil.enableScissor(listX, listY, listW, listH);
        for (int i = 0; i < rows.size(); i++) {
            float y = listY + i * (ROW_H + ROW_GAP) - scrollOffset;
            if (y + ROW_H < listY || y > listY + listH) continue;

            Row row = rows.get(i);
            boolean hovered = mouseX >= listX && mouseX <= listX + listW
                    && mouseY >= y && mouseY <= y + ROW_H
                    && mouseY >= listY && mouseY <= listY + listH;
            float ht = rowHover.getOrDefault(i, 0f);
            ht += ((hovered ? 1f : 0f) - ht) * 0.25f;
            rowHover.put(i, ht);

            int bg = i == selected ? COL_ROW_SELECTED
                    : RenderUtil.interpolateColor(COL_ROW, COL_ROW_HOVER, ht * 0.55f);

            if (i == selected) {
                RenderUtil.drawDropShadow(listX, y, listW, ROW_H, 7f, 1f, 8f, 0x44000000);
            }
            RenderUtil.drawRoundedRect(listX, y, listW, ROW_H, 8f, bg);
            if (i == selected) {
                RenderUtil.drawRoundedRect(listX, y + 6f, 3f, ROW_H - 12f, 1.5f, ACCENT);
            }

            if (row.kind == Row.NORMAL) {
                drawNormalRow(row, listX, y, listW, mouseX, mouseY);
            } else if (row.kind == Row.LAN) {
                drawLanRow(row, listX, y, listW);
            }
        }
        if (rows.isEmpty()) {
            String hint = "No servers yet";
            String hint2 = "Add a server or use Direct Connect to join a friend.";
            RenderUtil.drawCenteredString(hint, listX + listW / 2f, listY + listH / 2f - 16f,
                    0xFFFFFFFF, 15f);
            RenderUtil.drawCenteredString(hint2, listX + listW / 2f, listY + listH / 2f + 6f,
                    0xFF9AA3B2, 10f);
        }
        RenderUtil.disableScissor();

        // 滚动条
        float totalH = rows.size() * (ROW_H + ROW_GAP);
        if (totalH > listH) {
            float barH = Math.max(24f, listH * listH / totalH);
            float barY = listY + (scrollOffset / Math.max(1f, totalH - listH)) * (listH - barH);
            RenderUtil.drawRoundedRect(listX + listW - 6f, barY, 4f, barH, 2f, 0x4DFFFFFF);
        }
    }

    private void drawNormalRow(Row row, float listX, float y, float listW, int mouseX, int mouseY) {
        ServerData data = row.data;

        // 图标槽：圆角底 + 图标（图标 GL 队列在 nvg 帧后画）
        RenderUtil.drawRoundedRect(listX + 8f, y + (ROW_H - ICON_SIZE) / 2f, ICON_SIZE, ICON_SIZE, 6f, 0x55FFFFFF);

        // 名字
        float textX = listX + ICON_PAD + ICON_SIZE + 12f;
        RenderUtil.drawString(data.serverName, textX, y + 7f, COL_TEXT, 12f, RenderUtil.FONT_REGULAR, false);

        // MOTD（可能带 § 颜色码）
        String motd = data.serverMOTD != null ? data.serverMOTD : "";
        if (motd.length() > 40) motd = motd.substring(0, 40) + "...";
        RenderUtil.drawStringFormatted(motd, textX, y + 23f, COL_TEXT_MOTD, 9f, false);

        // 右侧：ping + 人数/版本
        String pingText;
        int pingColor;
        if (data.pingToServer == -2L) {
            pingText = "Pinging...";
            pingColor = 0xFF9AA3B2;
        } else if (data.pingToServer < 0L) {
            pingText = "No connection";
            pingColor = 0xFFFF5555;
        } else {
            pingText = data.pingToServer + "ms";
            pingColor = pingColor((int) data.pingToServer);
        }
        float pingW = RenderUtil.getStringWidth(pingText, 9f, RenderUtil.FONT_REGULAR);
        RenderUtil.drawString(pingText, listX + listW - 12f - pingW, y + 7f, pingColor, 9f, RenderUtil.FONT_REGULAR, false);

        // 版本/人数
        String info = data.populationInfo;
        if (data.version != 47) info = EnumChatFormatting.DARK_RED + data.gameVersion;
        if (info != null && !info.isEmpty()) {
            float infoW = RenderUtil.getStringWidth(info, 9f, RenderUtil.FONT_REGULAR);
            RenderUtil.drawStringFormatted(info, listX + listW - 12f - infoW, y + 23f, COL_TEXT_DIM, 9f, false);
        }

        // 图标：GL 队列画（在 nvg 帧后）
        final DynamicTexture tex = iconTextures.get(data.serverIP);
        final float iconX = listX + 8f;
        final float iconY = y + (ROW_H - ICON_SIZE) / 2f;
        if (tex != null) {
            final ResourceLocation rl = new ResourceLocation("servers/" + data.serverIP + "/icon");
            NanoVGQueue.glAfter(() -> {
                GlStateManager.color(1f, 1f, 1f, 1f);
                mc.getTextureManager().bindTexture(rl);
                Gui.drawModalRectWithCustomSizedTexture((int) iconX, (int) iconY, 0f, 0f,
                        (int) ICON_SIZE, (int) ICON_SIZE, 64f, 64f);
            });
        }
    }

    private void drawLanRow(Row row, float listX, float y, float listW) {
        RenderUtil.drawString(row.lan.getServerMotd(), listX + 12f, y + 8f, COL_TEXT, 12f, RenderUtil.FONT_REGULAR, false);
        RenderUtil.drawString(row.lan.getServerIpPort(), listX + 12f, y + 24f, COL_TEXT_DIM, 9f, RenderUtil.FONT_REGULAR, false);
        RenderUtil.drawString("LAN", listX + listW - 12f - RenderUtil.getStringWidth("LAN", 9f, RenderUtil.FONT_REGULAR),
                y + 8f, 0xFF55FF55, 9f, RenderUtil.FONT_REGULAR, false);
    }

    private static int pingColor(int ping) {
        if (ping < 0) return 0xFF808A99;
        if (ping < 80) return 0xFF55FF55;
        if (ping < 150) return 0xFFB0E057;
        if (ping < 300) return 0xFFFFD54F;
        if (ping < 600) return 0xFFFF9E3D;
        return 0xFFFF5555;
    }

    private void drawButton(float[] r, String text, int mouseX, int mouseY, boolean enabled, int index) {
        boolean hover = enabled && hitButton(mouseX, mouseY, r);
        buttonHover[index] += ((hover ? 1f : 0f) - buttonHover[index]) * 0.25f;
        float t = buttonHover[index];

        // 投影 + #202020 底板 + 悬停白雾（对齐 MenuButton），不画 outline
        RenderUtil.drawDropShadow(r[0], r[1], r[2], r[3], 8f, 1f, 6f,
                enabled ? RenderUtil.withAlpha(0xFF000000, 0.22f + 0.25f * t) : 0x1A000000);
        RenderUtil.drawRoundedRect(r[0], r[1], r[2], r[3], 6f,
                enabled ? RenderUtil.interpolateColor(0x55202020, 0x7A2A2A2A, t) : 0x3D181818);
        if (enabled && t > 0.01f) {
            RenderUtil.drawRoundedRect(r[0], r[1], r[2], r[3], 6f,
                    RenderUtil.withAlpha(0xFFFFFF, 0.16f * t));
        }
        float tw = RenderUtil.getStringWidth(text, 10f, RenderUtil.FONT_REGULAR);
        RenderUtil.drawString(text, r[0] + (r[2] - tw) / 2f,
                r[1] + (r[3] - RenderUtil.getTextHeight(10f, RenderUtil.FONT_REGULAR)) / 2f,
                enabled ? 0xFFFFFFFF : 0x80FFFFFF, 10f, RenderUtil.FONT_REGULAR, false);
    }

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

    private ResourceLocation backgroundTexture;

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
    //  行数据
    // ============================================================

    private static final class Row {
        static final int NORMAL = 0, LAN = 1;
        final int kind;
        final int index;
        final ServerData data;
        final LanServerDetector.LanServer lan;

        private Row(int kind, int index, ServerData data, LanServerDetector.LanServer lan) {
            this.kind = kind; this.index = index; this.data = data; this.lan = lan;
        }
        static Row normal(int index, ServerData data) { return new Row(NORMAL, index, data, null); }
        static Row lan(LanServerDetector.LanServer lan) { return new Row(LAN, -1, null, lan); }
    }

    // 兼容原版条目类（如果还引用）
    public void selectServer(int index) { this.selected = index; }
    public void connectToSelected() { onSelect(); }
    public OldServerPinger getOldServerPinger() { return oldServerPinger; }
    public ServerList getSavedServerList() { return savedServerList; }
    public void setHoveringText(String text) { this.hoveringText = text; }
    public boolean func_175392_a(Object entry, int index) { return index > 0; }
    public boolean func_175394_b(Object entry, int index) { return index < savedServerList.countServers() - 1; }
    public void func_175391_a(Object entry, int index, boolean shift) {}
    public void func_175393_b(Object entry, int index, boolean shift) {}
}