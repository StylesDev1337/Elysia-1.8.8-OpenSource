package dev.elysia.client.account;

import dev.elysia.client.util.notification.NotificationManager;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.elysia.client.account.auth.AuthBridge;
import net.minecraft.client.Minecraft;

import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.function.Consumer;

/**
 * Microsoft 正版登录。
 *
 * <p>MinecraftAuth 与新版 Gson 都跑在隔离类加载器里（见 {@link dev.elysia.client.account.auth.IsolatedAuthClassLoader}），
 * 本类<b>不 import 任何 net.raphimc / net.lenni0451 的类</b>，
 * 所有交互走 {@link AuthBridge} 的反射层，跨界只传 String。
 */
public class MicrosoftLoginManager {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    /** 登录链持久化位置（含 MSA refresh token，下次启动可静默恢复）。 */
    private static final Path ACCOUNT_FILE = Paths.get("Elysia", "account.json");

    // ==================== State ====================
    public enum State {
        IDLE,        // not started
        REQUESTING,  // requesting device code from Microsoft
        WAITING,     // device code received, waiting for user authorization in browser
        SUCCESS,     // login succeeded
        FAILED       // login failed
    }

    // 显式访问器（不走 lombok 注解处理器：-proc:none 编译也能产出完整类）
    private static volatile State state = State.IDLE;
    private static volatile String deviceCode = null;
    private static volatile String verificationUri = null;
    private static volatile String directUri = null;
    private static volatile String errorMessage = null;
    private static volatile String successName = null;

    // Optional state listener for UI
    private static volatile Consumer<State> stateListener = null;

    public static State getState() { return state; }
    public static String getDeviceCode() { return deviceCode; }
    public static String getVerificationUri() { return verificationUri; }
    public static String getDirectUri() { return directUri; }
    public static String getErrorMessage() { return errorMessage; }
    public static String getSuccessName() { return successName; }
    public static void setStateListener(Consumer<State> l) { stateListener = l; }

    // ==================== Public API ====================

    public static boolean isLoggingIn() {
        return state == State.REQUESTING || state == State.WAITING;
    }

    /** Reset to initial state (used on cancel / retry). */
    public static void reset() {
        if (isLoggingIn()) return;   // do not reset while a login is running
        state = State.IDLE;
        deviceCode = null;
        verificationUri = null;
        directUri = null;
        errorMessage = null;
        successName = null;
    }

    // ==================== Login flow ====================

    public static void startLogin() {
        if (isLoggingIn()) {
            NotificationManager.INSTANCE.sendInfo("Account", "A login is already in progress", 3000);
            return;
        }

        // Reset state
        deviceCode = null;
        verificationUri = null;
        directUri = null;
        errorMessage = null;
        successName = null;
        setState(State.REQUESTING);

        new Thread(() -> {
            try {
                // 设备码回调发生在登录线程上；Consumer 是 JDK 类，跨加载器无需 Proxy
                AuthBridge.AuthSession session = AuthBridge.deviceCodeLogin(dc -> {
                    deviceCode = dc.userCode;
                    verificationUri = dc.verificationUri;
                    directUri = dc.directUri;
                    setState(State.WAITING);
                    openBrowser(dc.directUri);
                });

                boolean ok = SessionSetter.setSession(session.name, session.accessToken, session.uuid);
                if (ok) {
                    // 登录链（含 refresh token）写盘，下次启动静默恢复
                    saveAuth(session.chainJson);
                    successName = session.name;
                    setState(State.SUCCESS);
                    Minecraft.getMinecraft().addScheduledTask(() ->
                            NotificationManager.INSTANCE.sendSuccess("Account", "Success! Welcome, " + session.name, 4000)
                    );
                } else {
                    errorMessage = "Session set failed";
                    setState(State.FAILED);
                    Minecraft.getMinecraft().addScheduledTask(() ->
                            NotificationManager.INSTANCE.sendWarn("Account", errorMessage, 7000)
                    );
                }

            } catch (Exception e) {
                e.printStackTrace();
                errorMessage = describeFailure(e);
                setState(State.FAILED);
                Minecraft.getMinecraft().addScheduledTask(() ->
                        NotificationManager.INSTANCE.sendWarn("Account", "Failed: " + errorMessage, 7000)
                );
            }
        }, "Elysia-MicrosoftLogin").start();
    }

    /** 网络类失败给一句可读提示（真异常仍打印在控制台），其余沿用原异常消息。 */
    private static String describeFailure(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof java.net.SocketTimeoutException)
                return "Network timeout — check connection/proxy and retry";
            if (t instanceof java.net.UnknownHostException)
                return "Cannot resolve auth server — check network/DNS";
        }
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

    private static void setState(State s) {
        state = s;
        Consumer<State> l = stateListener;
        if (l != null) {
            Minecraft.getMinecraft().addScheduledTask(() -> l.accept(s));
        }
    }

    private static void openBrowser(String uri) {
        if (uri == null || uri.isEmpty()) return;
        try {
            if (java.awt.Desktop.isDesktopSupported()
                    && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
                // Use a separate thread: browse() may block on some systems
                new Thread(() -> {
                    try {
                        java.awt.Desktop.getDesktop().browse(new java.net.URI(uri));
                    } catch (Exception e) {
                        System.err.println("[Elysia] Failed to open browser: " + e.getMessage());
                    }
                }, "Elysia-OpenBrowser").start();
            }
        } catch (Throwable t) {
            // HeadlessException or class not present
            System.err.println("[Elysia] Browser not supported in this environment: " + t.getMessage());
        }
    }

    // ============================================================
    //  Token 持久化
    // ============================================================

    public static boolean hasSavedAccount() {
        return Files.exists(ACCOUNT_FILE);
    }

    /** 把整条登录链（MSA/XBL/XSTS/Minecraft token）写盘。chainJson 由隔离世界序列化。 */
    private static void saveAuth(String chainJson) {
        try {
            // 用主程序的旧 Gson 纯粹做美化输出（对 JsonParser 只调实例方法 parse，兼容 2.2.4）
            JsonObject json = new JsonParser().parse(chainJson).getAsJsonObject();
            if (ACCOUNT_FILE.getParent() != null) Files.createDirectories(ACCOUNT_FILE.getParent());
            try (Writer writer = Files.newBufferedWriter(ACCOUNT_FILE, StandardCharsets.UTF_8)) {
                GSON.toJson(json, writer);
            }
        } catch (Throwable t) {
            System.err.println("[Elysia] Failed to save account: " + t);
        }
    }

    /**
     * 启动时恢复上次的登录态：读盘 → 隔离层反序列化 + refresh token 换新
     * → 应用到 Session。失败就静默保持离线，不影响启动。
     */
    public static void restoreSession() {
        // 由 ElysiaLauncher 启动时，会话已通过 --accessToken 等参数传入；不要再用旧的
        // account.json 在后台刷新并覆盖启动器选择的账号。
        if (Boolean.getBoolean("elysia.skipAccountRestore")) return;
        if (!Files.exists(ACCOUNT_FILE)) return;

        new Thread(() -> {
            try {
                String chainJson = new String(Files.readAllBytes(ACCOUNT_FILE), StandardCharsets.UTF_8);
                AuthBridge.AuthSession session = AuthBridge.restore(chainJson);

                if (SessionSetter.setSession(session.name, session.accessToken, session.uuid)) {
                    successName = session.name;
                    setState(State.SUCCESS);
                    // 刷新后的 token 写回，延长下次可用时间
                    saveAuth(session.chainJson);
                    Minecraft.getMinecraft().addScheduledTask(() ->
                            NotificationManager.INSTANCE.sendSuccess("Account", "Welcome back, " + session.name, 10000)
                    );
                } else {
                    System.err.println("[Elysia] Restore session failed (setSession)");
                }
            } catch (Throwable t) {
                // 过期 / 网络不可用：保持离线登录，不打扰玩家
                System.err.println("[Elysia] Could not restore account: " + t);
            }
        }, "Elysia-AccountRestore").start();
    }

    /** 退出登录：删掉持久化文件（当前会话保持不动，重进游戏变离线）。 */
    public static void logout() {
        try {
            Files.deleteIfExists(ACCOUNT_FILE);
        } catch (Exception e) {
            System.err.println("[Elysia] Failed to delete account file: " + e.getMessage());
        }
        successName = null;
        state = State.IDLE;
    }
}
