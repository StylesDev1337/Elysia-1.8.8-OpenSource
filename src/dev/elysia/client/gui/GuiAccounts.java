package dev.elysia.client.gui;

import dev.elysia.client.ElysiaClient;
import dev.elysia.client.account.MicrosoftLoginManager;
import dev.elysia.client.account.SessionSetter;
import cc.polyfrost.oneconfig.renderer.NanoVGHelper;
import dev.elysia.client.nvg.NanoVGQueue;
import dev.elysia.client.nvg.render.RenderUtil;
import dev.elysia.client.util.client.Animation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;
import org.lwjgl.util.glu.Project;

import java.io.IOException;

/**
 * Elysia 账户管理界面。
 *
 * 视觉与主菜单 / 多人游戏列表保持一致：模糊全景背景 + 压暗遮罩 +
 * 居中毛玻璃面板 + 自绘圆角按钮（悬停动画）。
 */
public class GuiAccounts extends GuiScreen {

    private static final ResourceLocation[] PANORAMA = new ResourceLocation[]{
            new ResourceLocation("textures/gui/title/background/panorama_0.png"),
            new ResourceLocation("textures/gui/title/background/panorama_1.png"),
            new ResourceLocation("textures/gui/title/background/panorama_2.png"),
            new ResourceLocation("textures/gui/title/background/panorama_3.png"),
            new ResourceLocation("textures/gui/title/background/panorama_4.png"),
            new ResourceLocation("textures/gui/title/background/panorama_5.png")
    };

    private static final int TEXT = 0xFFE8EAEE;
    private static final int TEXT_DIM = 0xFF9AA0AC;
    private static final int ACCENT = 0xFF4A90D9;
    private static final int ACCENT_LIGHT = 0xFF6AAEF0;
    private static final int COLOR_OK = 0xFF55D98A;
    private static final int COLOR_WARN = 0xFFF2C14E;
    private static final int COLOR_ERR = 0xFFE06C6C;

    private static final String DEFAULT_HINT =
            "Sign in with Microsoft to play online, or enter a username above for offline mode.";

    private static final int BTN_MS = 1;
    private static final int BTN_OFFLINE = 2;
    private static final int BTN_BACK = 3;
    private static final int BTN_LOGOUT = 4;

    private enum Tone {INFO, WAITING, SUCCESS, ERROR}

    private final GuiScreen parent;

    private GuiTextField offlineName;

    // 动画 / 背景
    private DynamicTexture viewportTexture;
    private ResourceLocation backgroundTexture;
    private int panoramaTimer;

    // 布局（在 initGui 中计算）
    private float panelX, panelY, panelW, panelH;
    private float fieldX, fieldY, fieldW, fieldH;
    private float cardX, cardY, cardW, cardH;
    private float boxX, boxY, boxW, boxH;
    private boolean compact;
    private final java.util.List<Btn> buttons = new java.util.ArrayList<>();

    // 状态提示（登录回调在后台线程触发，因此用 volatile）
    private volatile String statusText = DEFAULT_HINT;
    private volatile String statusCode = null;
    private volatile Tone statusTone = Tone.INFO;

    public GuiAccounts(GuiScreen parent) {
        this.parent = parent;
    }

    // ============================================================
    //  生命周期
    // ============================================================

    @Override
    public void initGui() {
        buttonList.clear();
        buttons.clear();

        compact = height < 350;
        buildLayout();

        float textY = fieldY + (fieldH - 8f) / 2f;
        offlineName = new GuiTextField(0, fontRendererObj,
                Math.round(fieldX + 12f), Math.round(textY),
                Math.round(fieldW - 24f), 8);
        offlineName.setEnableBackgroundDrawing(false);
        offlineName.setTextColor(0xFFFFFFFF);
        offlineName.setDisabledTextColour(0xFF8A909C);
        offlineName.setMaxStringLength(16);
        offlineName.setText(Minecraft.getMinecraft().getSession().getUsername());
        offlineName.setCursorPositionEnd();
        ElysiaClient.INSTANCE.wallpaperEngine.shuffle();

        buttons.add(new Btn(BTN_MS, "", Style.PRIMARY,
                fieldX, getMsBtnY(), fieldW, getBtnH()));
        buttons.add(new Btn(BTN_OFFLINE, "Login", Style.SECONDARY,
                fieldX + fieldW - getOfflineBtnW(), fieldY, getOfflineBtnW(), getBtnH()));
        buttons.add(new Btn(BTN_LOGOUT, "Logout", Style.DANGER,
                getLogoutX(), getFooterY(), getLogoutW(), getFooterH()));
        buttons.add(new Btn(BTN_BACK, "Back", Style.GHOST,
                fieldX + fieldW - getBackW(), getFooterY(), getBackW(), getFooterH()));

        if (viewportTexture == null) {
            viewportTexture = new DynamicTexture(256, 256);
            backgroundTexture = mc.getTextureManager()
                    .getDynamicTextureLocation("background", viewportTexture);
        }

        MicrosoftLoginManager.setStateListener(this::applyManagerState);
        applyManagerState(MicrosoftLoginManager.getState());
    }

    @Override
    public void onGuiClosed() {
        MicrosoftLoginManager.setStateListener(null);
    }

    @Override
    public void updateScreen() {
        ++panoramaTimer;
        if (offlineName != null) offlineName.updateCursorCounter();
    }

    private void buildLayout() {
        float sidePad = 16f;
        float padX = compact ? 14f : 18f;
        float topPad = compact ? 10f : 12f;
        float bottomPad = compact ? 10f : 12f;

        float headerH = compact ? 36f : 44f;
        float hCard = compact ? 38f : 44f;
        float hBox = compact ? 38f : 44f;
        float btnH = compact ? 26f : 32f;
        float footerH = compact ? 24f : 26f;
        float gap = compact ? 8f : 10f;
        float labelH = compact ? 12f : 15f;

        panelW = Math.min(400f, width - sidePad * 2f);
        panelH = topPad + headerH + 6f + hCard + gap
                + labelH + 4f + btnH + gap
                + labelH + 4f + btnH + gap
                + hBox + gap + footerH + bottomPad;
        panelX = Math.round((width - panelW) / 2f);
        panelY = Math.round((height - panelH) / 2f);
        if (panelY < 4f) panelY = 4f;

        padX = compact ? 14f : 16f;
        fieldX = panelX + padX;
        fieldW = panelW - padX * 2f;

        cardX = fieldX;
        cardY = panelY + topPad + headerH + 6f;
        cardW = fieldW;
        cardH = hCard;

        float labelOffY = cardY + hCard + gap;
        float labelMsY = labelOffY + labelH + 4f + btnH + gap;

        fieldY = labelOffY + labelH + 4f;
        fieldH = btnH;

        boxX = fieldX;
        boxY = labelMsY + labelH + 4f + btnH + gap;
        boxW = fieldW;
        boxH = hBox;

        storeHeaderH = headerH;
        storeTopPad = topPad;
        storeLabelOffY = labelOffY;
        storeLabelMsY = labelMsY;
        storeBtnH = btnH;
        storeGap = gap;
        storeFooterH = footerH;
        storeLabelH = labelH;
    }

    private float storeHeaderH, storeTopPad, storeLabelOffY, storeLabelMsY;
    private float storeBtnH, storeGap, storeFooterH, storeLabelH;

    private float getBtnH() {
        return storeBtnH;
    }

    private float getOfflineBtnW() {
        return compact ? 78f : 96f;
    }

    private float getMsBtnY() {
        return storeLabelMsY + storeLabelH + 4f;
    }

    private float getFooterY() {
        return boxY + boxH + storeGap;
    }

    private float getFooterH() {
        return storeFooterH;
    }

    private float getBackW() {
        return compact ? 84f : 96f;
    }

    private float getLogoutW() {
        return compact ? 92f : 104f;
    }

    private float getLogoutX() {
        return fieldX + fieldW - getBackW() - 8f - getLogoutW();
    }

    // ============================================================
    //  状态同步
    // ============================================================

    private void applyManagerState(MicrosoftLoginManager.State state) {
        switch (state) {
            case REQUESTING:
                statusTone = Tone.WAITING;
                statusCode = null;
                statusText = "Requesting device code from Microsoft...";
                break;
            case WAITING:
                statusTone = Tone.WAITING;
                statusCode = MicrosoftLoginManager.getDeviceCode();
                String uri = MicrosoftLoginManager.getVerificationUri();
                statusText = "Open " + (uri == null ? "the link" : uri) + " and enter this code";
                break;
            case SUCCESS:
                statusTone = Tone.SUCCESS;
                statusCode = null;
                statusText = "Logged in as " + MicrosoftLoginManager.getSuccessName()
                        + "  -  restart or reconnect to apply";
                break;
            case FAILED:
                statusTone = Tone.ERROR;
                statusCode = null;
                statusText = "Login failed: " + MicrosoftLoginManager.getErrorMessage();
                break;
            default:
                statusTone = Tone.INFO;
                statusCode = null;
                statusText = DEFAULT_HINT;
                break;
        }
    }

    // ============================================================
    //  绘制
    // ============================================================

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        // 全景背景
        GlStateManager.disableAlpha();
//        renderSkybox(mouseX, mouseY, partialTicks);
        ElysiaClient.INSTANCE.wallpaperEngine.render(this.width, this.height);
        GlStateManager.enableAlpha();

        // 压暗遮罩
        RenderUtil.drawRect(0, 0, width, height, 0x70000000);

        // 面板：阴影 + 毛玻璃 + 细描边
        RenderUtil.drawDropShadow(panelX, panelY, panelW, panelH, 14f, 2f, 18f, 0x8A000000);
        RenderUtil.drawRoundedRectWithBlur(panelX, panelY, panelW, panelH, 16f, 0xC8101018);
        RenderUtil.drawRoundedOutline(panelX, panelY, panelW, panelH, 16f, 1f, 0, 0x26FFFFFF);

        drawHeader();
        drawCurrentCard();
        drawOfflineSection();
        drawMicrosoftSection();
        drawStatusBox();
        drawMainButtons(mouseX, mouseY);
        drawFooter(mouseX, mouseY);

        // 输入框文字：原版 GL 必须排到 NanoVGQueue.glAfter（flush 在 drawScreen 返回后执行，
        // 直接画会被随后 flush 的面板盖住）
        NanoVGQueue.glAfter(() -> {
            if (offlineName != null) offlineName.drawTextBox();
        });
    }

    private void drawHeader() {
        float hx = panelX + 18f;
        float hy = panelY + storeTopPad;

        RenderUtil.drawRoundedRect(hx, hy + (storeHeaderH - 18f) / 2f - 2f, 3f, 18f, 1.5f, ACCENT);
        RenderUtil.drawString("Accounts", hx + 10f, hy + (storeHeaderH - RenderUtil.getStringHeight(17f)) / 2f - 2f,
                0xFFFFFFFF, 17f, RenderUtil.FONT_SEMIBOLD, false);

        // 右上角登录令牌状态胶囊
        boolean saved = MicrosoftLoginManager.hasSavedAccount();
        String pillText = saved ? "Auto-login" : "No token";
        int pillColor = saved ? COLOR_OK : TEXT_DIM;
        float textW = RenderUtil.getStringWidth(pillText, 9.5f, RenderUtil.FONT_REGULAR);
        float pillH = compact ? 18f : 20f;
        float pillW = textW + 26f;
        float pillX = panelX + panelW - 18f - pillW;
        float pillY = hy + (storeHeaderH - pillH) / 2f - 2f;

        RenderUtil.drawRoundedRect(pillX, pillY, pillW, pillH, pillH / 2f, RenderUtil.withAlpha(pillColor, 0.14f));
        RenderUtil.drawRoundedOutline(pillX, pillY, pillW, pillH, pillH / 2f, 1f, 0,
                RenderUtil.withAlpha(pillColor, 0.35f));
        RenderUtil.drawCircle(pillX + 10f, pillY + pillH / 2f, 2.6f, pillColor);
        RenderUtil.drawString(pillText, pillX + 17f,
                pillY + (pillH - RenderUtil.getStringHeight(9.5f)) / 2f,
                pillColor, 9.5f, RenderUtil.FONT_REGULAR, false);

        // 分隔线
        float divY = panelY + storeTopPad + storeHeaderH - 2f;
        RenderUtil.drawRect(panelX + 16f, divY, panelW - 32f, 1f, 0x1AFFFFFF);
    }

    private void drawCurrentCard() {
        RenderUtil.drawRoundedRect(cardX, cardY, cardW, cardH, 10f, 0x14FFFFFF);
        RenderUtil.drawRoundedOutline(cardX, cardY, cardW, cardH, 10f, 1f, 0, 0x14FFFFFF);

        String username = Minecraft.getMinecraft().getSession().getUsername();
        float avatarR = compact ? 11f : 13f;
        float avatarCx = cardX + 14f + avatarR;
        float avatarCy = cardY + cardH / 2f;

        RenderUtil.drawCircle(avatarCx, avatarCy, avatarR, RenderUtil.withAlpha(ACCENT, 0.28f));
        RenderUtil.drawRoundedOutline(avatarCx - avatarR, avatarCy - avatarR, avatarR * 2f, avatarR * 2f,
                avatarR, 1f, 0, RenderUtil.withAlpha(ACCENT, 0.55f));

        String initial = username.isEmpty() ? "?" : username.substring(0, 1).toUpperCase();
        float iw = RenderUtil.getStringWidth(initial, compact ? 11f : 12f, RenderUtil.FONT_SEMIBOLD);
        float ih = RenderUtil.getStringHeight(compact ? 11f : 12f);
        RenderUtil.drawString(initial, avatarCx - iw / 2f, avatarCy - ih / 2f,
                0xFFFFFFFF, compact ? 11f : 12f, RenderUtil.FONT_SEMIBOLD, false);

        float tx = cardX + 14f + avatarR * 2f + 10f;
        RenderUtil.drawString("CURRENT ACCOUNT", tx, cardY + (compact ? 7f : 9f),
                TEXT_DIM, 8.5f, RenderUtil.FONT_REGULAR, false);
        RenderUtil.drawString(username, tx, cardY + (compact ? 19f : 23f),
                0xFFFFFFFF, 12.5f, RenderUtil.FONT_SEMIBOLD, false);
    }

    private void drawSectionLabel(String label, float x, float y) {
        RenderUtil.drawString(label, x, y, TEXT_DIM, 8.5f, RenderUtil.FONT_REGULAR, false);
    }

    private void drawOfflineSection() {
        drawSectionLabel("OFFLINE ACCOUNT", fieldX + 2f, storeLabelOffY);

        boolean focused = offlineName != null && offlineName.isFocused();
        RenderUtil.drawRoundedRect(fieldX, fieldY, fieldW, fieldH, 8f,
                focused ? 0x99141620 : 0x660E1016);
        RenderUtil.drawRoundedOutline(fieldX, fieldY, fieldW, fieldH, 8f, 1f, 0,
                focused ? RenderUtil.withAlpha(ACCENT, 0.9f) : 0x22FFFFFF);
    }

    private void drawMicrosoftSection() {
        drawSectionLabel("MICROSOFT ACCOUNT", fieldX + 2f, storeLabelMsY);
    }

    private void drawStatusBox() {
        RenderUtil.drawRoundedRect(boxX, boxY, boxW, boxH, 10f, 0x33000000);
        RenderUtil.drawRoundedOutline(boxX, boxY, boxW, boxH, 10f, 1f, 0, 0x14FFFFFF);

        Tone tone = statusTone;
        String code = statusCode;
        String text = statusText == null ? "" : statusText;

        int toneColor;
        switch (tone) {
            case WAITING:
                toneColor = COLOR_WARN;
                break;
            case SUCCESS:
                toneColor = COLOR_OK;
                break;
            case ERROR:
                toneColor = COLOR_ERR;
                break;
            default:
                toneColor = ACCENT;
                break;
        }

        float contentX = boxX + 14f;
        float contentW = boxW - 28f - 14f;

        if (code != null && !code.isEmpty()) {
            // 两行：提示 + 设备码
            float line1Y = boxY + boxH / 2f - 15f;
            RenderUtil.drawCircle(boxX + 14f, boxY + boxH / 2f, 3.2f, toneColor);
            RenderUtil.drawString(text, contentX, line1Y, 0xFFC6CBD4, 9.5f, RenderUtil.FONT_REGULAR, false);
            RenderUtil.drawString(code, contentX, line1Y + 14f, toneColor, 13.5f,
                    RenderUtil.FONT_SEMIBOLD, false);
        } else {
            float size = 9.5f;
            float lineH = compact ? 11.5f : 12.5f;
            float wrappedH = RenderUtil.getWrappedStringHeight(text, contentW, size, lineH, RenderUtil.FONT_REGULAR);
            float startY = boxY + (boxH - wrappedH) / 2f;
            RenderUtil.drawCircle(boxX + 14f, boxY + boxH / 2f, 3.2f, toneColor);
            int textColor = (tone == Tone.SUCCESS || tone == Tone.ERROR) ? toneColor : 0xFFB8BEC9;
            RenderUtil.drawWrappedString(text, contentX, startY, contentW, textColor, size, lineH,
                    RenderUtil.FONT_REGULAR);
        }
    }

    private void drawFooter(int mouseX, int mouseY) {
        for (Btn b : buttons) {
            if (b.id == BTN_BACK || b.id == BTN_LOGOUT) {
                drawButton(b, mouseX, mouseY);
            }
        }
    }

    private void drawButton(Btn b, int mouseX, int mouseY) {
        boolean over = mouseX >= b.x && mouseX <= b.x + b.w
                && mouseY >= b.y && mouseY <= b.y + b.h;
        boolean hovered = over && b.enabled;
        b.hover.setTarget(hovered ? 1f : 0f);
        b.hover.update();
        float t = Animation.easeOutCubic(b.hover.get());
        float alpha = b.enabled ? 1f : 0.4f;

        float r = 8f;

        switch (b.style) {
            case PRIMARY: {
                int c1 = RenderUtil.interpolateColor(ACCENT, 0xFF7DBBFF, t);
                int c2 = RenderUtil.interpolateColor(ACCENT_LIGHT, 0xFF93C8FF, t);
                RenderUtil.drawGradientRoundedRect(b.x, b.y, b.w, b.h,
                        RenderUtil.withAlpha(c1, alpha), RenderUtil.withAlpha(c2, alpha),
                        r, NanoVGHelper.GradientDirection.RIGHT);
                // 顶部细高光
                RenderUtil.drawRoundedRect(b.x + 1f, b.y + 1f, b.w - 2f, 1f, 0.5f,
                        RenderUtil.withAlpha(0xFFFFFFFF, 0.16f * alpha));
                int lc = RenderUtil.withAlpha(0xFFFFFFFF, alpha);
                drawCenteredLabel(b.label, b.x + b.w / 2f, b.y + b.h / 2f, lc, 11.5f, true);
                break;
            }
            case SECONDARY: {
                int fill = RenderUtil.withAlpha(0xFFFFFFFF, (0.10f + 0.08f * t) * alpha);
                int outline = RenderUtil.interpolateColor(
                        RenderUtil.withAlpha(0xFFFFFF, 0.18f * alpha),
                        RenderUtil.withAlpha(0x4A90D9, 0.85f * alpha), t);
                RenderUtil.drawRoundedRect(b.x, b.y, b.w, b.h, r, fill);
                RenderUtil.drawRoundedOutline(b.x, b.y, b.w, b.h, r, 1f, 0, outline);
                int lc = RenderUtil.interpolateColor(
                        RenderUtil.withAlpha(TEXT, 0.92f * alpha),
                        RenderUtil.withAlpha(0xFFFFFFFF, alpha), t);
                drawCenteredLabel(b.label, b.x + b.w / 2f, b.y + b.h / 2f, lc, 10.5f, true);
                break;
            }
            case DANGER: {
                if (t > 0.01f) {
                    RenderUtil.drawRoundedRect(b.x, b.y, b.w, b.h, r,
                            RenderUtil.withAlpha(COLOR_ERR, 0.14f * t * alpha));
                }
                int lc = RenderUtil.interpolateColor(
                        RenderUtil.withAlpha(0xFFC48A8A, alpha),
                        RenderUtil.withAlpha(0xFFFF9E9E, alpha), t);
                drawCenteredLabel(b.label, b.x + b.w / 2f, b.y + b.h / 2f, lc, 10.5f, false);
                break;
            }
            case GHOST:
            default: {
                if (t > 0.01f) {
                    RenderUtil.drawRoundedRect(b.x, b.y, b.w, b.h, r,
                            RenderUtil.withAlpha(0xFFFFFFFF, 0.10f * t * alpha));
                }
                int lc = RenderUtil.interpolateColor(
                        RenderUtil.withAlpha(TEXT_DIM, alpha),
                        RenderUtil.withAlpha(0xFFFFFFFF, alpha), t);
                drawCenteredLabel(b.label, b.x + b.w / 2f, b.y + b.h / 2f, lc, 10.5f, false);
                break;
            }
        }
    }

    private static void drawCenteredLabel(String s, float cx, float cy, int color,
                                          float size, boolean semibold) {
        if (s == null || s.isEmpty()) return;
        float tw = RenderUtil.getStringWidth(s, size, semibold ? RenderUtil.FONT_SEMIBOLD : RenderUtil.FONT_REGULAR);
        float th = RenderUtil.getStringHeight(size);
        RenderUtil.drawString(s, cx - tw / 2f, cy - th / 2f, color, size,
                semibold ? RenderUtil.FONT_SEMIBOLD : RenderUtil.FONT_REGULAR, false);
    }

    /** 更新主操作按钮（微软登录 / 离线登录）的文案与可用状态并绘制。 */
    private void drawMainButtons(int mouseX, int mouseY) {
        boolean loggingIn = MicrosoftLoginManager.isLoggingIn();
        for (Btn b : buttons) {
            if (b.id == BTN_MS) {
                b.label = loggingIn
                        ? (MicrosoftLoginManager.getState() == MicrosoftLoginManager.State.WAITING
                        ? "Waiting for authorization..." : "Requesting code...")
                        : "Login with Microsoft";
                b.setEnabled(!loggingIn);
            } else if (b.id == BTN_OFFLINE) {
                b.setEnabled(!loggingIn);
            }
        }
        for (Btn b : buttons) {
            if (b.id == BTN_MS || b.id == BTN_OFFLINE) {
                drawButton(b, mouseX, mouseY);
            }
        }
    }

    // ============================================================
    //  输入
    // ============================================================

    @Override
    protected void actionPerformed(net.minecraft.client.gui.GuiButton button) throws IOException {
        // 所有按钮均为自绘，不使用 GuiButton
    }

    private void handleAction(int id) {
        switch (id) {
            case BTN_MS:
                if (MicrosoftLoginManager.isLoggingIn()) return;
                MicrosoftLoginManager.startLogin();
                break;
            case BTN_OFFLINE:
                if (MicrosoftLoginManager.isLoggingIn()) return;
                loginOffline();
                break;
            case BTN_LOGOUT:
                MicrosoftLoginManager.logout();
                statusTone = Tone.INFO;
                statusCode = null;
                statusText = "Token cleared (current session unchanged)";
                break;
            case BTN_BACK:
                mc.displayGuiScreen(parent);
                break;
            default:
                break;
        }
    }

    private void loginOffline() {
        String name = offlineName.getText().trim();
        if (name.isEmpty() || name.length() > 16) {
            statusTone = Tone.ERROR;
            statusCode = null;
            statusText = "Invalid username (1-16 characters)";
            return;
        }
        boolean ok = SessionSetter.setSession(name, "0", offlineUuid(name));
        statusTone = ok ? Tone.SUCCESS : Tone.ERROR;
        statusCode = null;
        statusText = ok ? "Offline login: " + name : "Offline login failed";
    }

    /** 离线 UUID：与原版 OfflinePlayer UUID 规则一致。 */
    private static String offlineUuid(String name) {
        try {
            java.util.UUID uuid = java.util.UUID.nameUUIDFromBytes(
                    ("OfflinePlayer:" + name).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return uuid.toString().replace("-", "");
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (keyCode == Keyboard.KEY_ESCAPE) {
            mc.displayGuiScreen(parent);
            return;
        }
        if (offlineName != null && offlineName.isFocused()) {
            if (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER) {
                if (!MicrosoftLoginManager.isLoggingIn()) loginOffline();
                return;
            }
            offlineName.textboxKeyTyped(typedChar, keyCode);
            return;
        }
        super.keyTyped(typedChar, keyCode);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        if (mouseButton != 0) return;

        for (Btn b : buttons) {
            if (!b.enabled) continue;
            if (mouseX < b.x || mouseX > b.x + b.w || mouseY < b.y || mouseY > b.y + b.h) continue;
            mc.getSoundHandler().playSound(
                    PositionedSoundRecord.create(new ResourceLocation("gui.button.press"), 1.0F));
            handleAction(b.id);
            return;
        }

        boolean inField = mouseX >= fieldX && mouseX <= fieldX + fieldW
                && mouseY >= fieldY && mouseY <= fieldY + fieldH;
        if (inField) {
            offlineName.setFocused(true);
            String text = offlineName.getText();
            float textStart = fieldX + 12f;
            String trimmed = fontRendererObj.trimStringToWidth(text, Math.max(0, Math.round(mouseX - textStart)));
            offlineName.setCursorPosition(trimmed.length());
        } else {
            offlineName.setFocused(false);
        }
    }

    // ============================================================
    //  全景背景（原版渲染方式：256×256 渲染 + 多次模糊）
    // ============================================================

    private void renderSkybox(int mouseX, int mouseY, float partialTicks) {
        mc.getFramebuffer().unbindFramebuffer();
        GlStateManager.viewport(0, 0, 256, 256);
        drawPanorama(partialTicks);
        for (int i = 0; i < 7; i++) rotateAndBlurSkybox();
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

    private void drawPanorama(float partialTicks) {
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

    private void rotateAndBlurSkybox() {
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
    //  按钮模型
    // ============================================================

    private enum Style {PRIMARY, SECONDARY, GHOST, DANGER}

    private static final class Btn {
        final int id;
        String label;
        final Style style;
        final float x, y, w, h;
        boolean enabled = true;
        final Animation hover = new Animation(0f, 18f);

        Btn(int id, String label, Style style, float x, float y, float w, float h) {
            this.id = id;
            this.label = label;
            this.style = style;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }

        void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }
    }
}
