package dev.elysia.client.gui;

import dev.elysia.client.account.MicrosoftLoginManager;
import dev.elysia.client.account.SessionSetter;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.Minecraft;

import java.io.IOException;

public class GuiAccounts extends GuiScreen {

    private final GuiScreen parent;

    private GuiTextField offlineName;
    private GuiButton msLoginButton;
    private GuiButton offlineLoginButton;

    private String statusLine = "";

    public GuiAccounts(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        buttonList.clear();

        int cx = width / 2;

        offlineName = new GuiTextField(0, fontRendererObj, cx - 100, height / 2 - 10, 200, 20);
        offlineName.setMaxStringLength(16);
        offlineName.setText(Minecraft.getMinecraft().getSession().getUsername());

        msLoginButton = new GuiButton(1, cx - 100, height / 2 + 20, 200, 20, "Login with Microsoft");
        offlineLoginButton = new GuiButton(2, cx - 100, height / 2 + 45, 200, 20, "Login Offline");
        GuiButton logout = new GuiButton(4, cx - 100, height / 2 + 70, 200, 20, "Logout (forget token)");
        GuiButton back = new GuiButton(3, cx - 100, height / 2 + 95, 200, 20, "Back");

        buttonList.add(msLoginButton);
        buttonList.add(offlineLoginButton);
        buttonList.add(logout);
        buttonList.add(back);

        MicrosoftLoginManager.setStateListener(state -> {
            switch (state) {
                case REQUESTING:
                    statusLine = "Requesting device code...";
                    break;
                case WAITING:
                    statusLine = "Code: " + MicrosoftLoginManager.getDeviceCode()
                            + "  |  " + MicrosoftLoginManager.getVerificationUri();
                    break;
                case SUCCESS:
                    statusLine = "Logged in as " + MicrosoftLoginManager.getSuccessName()
                            + " (reconnect to apply)";
                    break;
                case FAILED:
                    statusLine = "Failed: " + MicrosoftLoginManager.getErrorMessage();
                    break;
                default:
                    statusLine = "";
                    break;
            }
        });
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();

        drawCenteredString(fontRendererObj, "Accounts", width / 2, height / 2 - 60, 0xFFFFFF);
        drawCenteredString(fontRendererObj,
                "Current: " + Minecraft.getMinecraft().getSession().getUsername(),
                width / 2, height / 2 - 45, 0xAAAAAA);
        if (MicrosoftLoginManager.hasSavedAccount()) {
            drawCenteredString(fontRendererObj, "Saved token: yes (auto-login on restart)",
                    width / 2, height / 2 - 32, 0x55FF55);
        } else {
            drawCenteredString(fontRendererObj, "Saved token: none",
                    width / 2, height / 2 - 32, 0x888888);
        }

        offlineName.drawTextBox();

        if (!statusLine.isEmpty()) {
            drawCenteredString(fontRendererObj, statusLine, width / 2, height / 2 + 72, 0xFFFF55);
        }

        msLoginButton.enabled = !MicrosoftLoginManager.isLoggingIn();
        offlineLoginButton.enabled = !MicrosoftLoginManager.isLoggingIn();

        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        switch (button.id) {
            case 1:
                MicrosoftLoginManager.startLogin();
                break;
            case 2:
                loginOffline();
                break;
            case 4:
                MicrosoftLoginManager.logout();
                statusLine = "Token cleared (current session unchanged)";
                break;
            case 3:
                mc.displayGuiScreen(parent);
                break;
            default:
                break;
        }
    }

    private void loginOffline() {
        String name = offlineName.getText().trim();
        if (name.isEmpty() || name.length() > 16) {
            statusLine = "Invalid username";
            return;
        }
        boolean ok = SessionSetter.setSession(name, "0", offlineUuid(name));
        statusLine = ok ? "Offline login: " + name : "Offline login failed";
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
        if (offlineName.isFocused()) {
            offlineName.textboxKeyTyped(typedChar, keyCode);
            return;
        }
        super.keyTyped(typedChar, keyCode);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        offlineName.mouseClicked(mouseX, mouseY, mouseButton);
    }

    @Override
    public void updateScreen() {
        offlineName.updateCursorCounter();
    }
}
