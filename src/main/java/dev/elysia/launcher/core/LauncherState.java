package dev.elysia.launcher.core;

import dev.elysia.launcher.auth.Account;
import dev.elysia.launcher.auth.AccountStore;
import dev.elysia.launcher.auth.MicrosoftAuth;
import dev.elysia.launcher.update.ReleaseInfo;
import dev.elysia.launcher.update.UpdateChecker;
import dev.elysia.launcher.update.UpdateInstaller;
import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** 启动器运行时状态：配置、账号、更新与游戏进程。所有属性都在 FX 线程上更新。 */
public final class LauncherState {

    public final LauncherConfig config;
    public final AccountStore accounts;
    public final InstalledState installed;
    public final MicrosoftAuth auth = new MicrosoftAuth();

    private final ExecutorService io = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "ElysiaLauncher-IO");
        t.setDaemon(true);
        return t;
    });

    // ---- 账号 ----
    public final ObservableList<Account> accountList = FXCollections.observableArrayList();
    public final ObjectProperty<Account> activeAccount = new SimpleObjectProperty<>();

    // ---- 版本 / 更新 ----
    public final StringProperty installedVersion = new SimpleStringProperty("");
    public final StringProperty installedNotes = new SimpleStringProperty("");
    public final ObjectProperty<ReleaseInfo> latestRelease = new SimpleObjectProperty<>();
    public final StringProperty updateStatus = new SimpleStringProperty("尚未检查更新");
    public final BooleanProperty checking = new SimpleBooleanProperty(false);
    public final BooleanProperty updating = new SimpleBooleanProperty(false);
    public final DoubleProperty downloadProgress = new SimpleDoubleProperty(-1);
    public final StringProperty downloadDetail = new SimpleStringProperty("");

    // ---- 启动 ----
    public final BooleanProperty launching = new SimpleBooleanProperty(false);
    public final BooleanProperty gameRunning = new SimpleBooleanProperty(false);
    private Process gameProcess;
    private Path lastGameLog;

    /** UI 设置的回调：非致命错误/提示用 toast 展示。 */
    public Consumer<String> errorToast = s -> {
    };

    public LauncherState() {
        this.config = ConfigStore.load();
        this.accounts = new AccountStore();
        this.installed = InstalledState.load();
        syncAccounts();
        refreshInstalledVersion();
    }

    public void saveConfig() {
        ConfigStore.save(config);
    }

    // ==================================================================
    // 账号
    // ==================================================================

    public void syncAccounts() {
        accountList.setAll(accounts.accounts());
        activeAccount.set(accounts.active());
    }

    public void setActiveAccount(Account a) {
        if (a == null) return;
        accounts.setActive(a.uuid);
        syncAccounts();
    }

    public void removeAccount(Account a) {
        if (a == null) return;
        accounts.remove(a.uuid);
        syncAccounts();
    }

    /** 后台执行设备码登录；回调都在 FX 线程上。 */
    public void loginAsync(Consumer<MicrosoftAuth.DeviceCode> onCode, BooleanSupplier cancelled,
                           Consumer<Account> onSuccess, Consumer<String> onError) {
        io.submit(() -> {
            try {
                MicrosoftAuth.Session session = auth.login(onCode, cancelled);
                Account account = accounts.upsert(session);
                Platform.runLater(() -> {
                    syncAccounts();
                    onSuccess.accept(account);
                });
            } catch (Exception e) {
                String msg = message(e);
                Platform.runLater(() -> onError.accept(msg));
            }
        });
    }

    /** 用 refresh token 换新 Minecraft token，并写回账号文件。 */
    public void refreshAccountAsync(Account account, Runnable onSuccess, Consumer<String> onError) {
        io.submit(() -> {
            try {
                MicrosoftAuth.Session s = auth.refresh(account.refreshToken);
                accounts.updateTokens(account, s);
                Platform.runLater(() -> {
                    syncAccounts();
                    if (onSuccess != null) onSuccess.run();
                });
            } catch (Exception e) {
                String msg = message(e);
                Platform.runLater(() -> {
                    if (onError != null) onError.accept(msg);
                });
            }
        });
    }

    // ==================================================================
    // 版本 / 更新
    // ==================================================================

    public Path gameJarPath() {
        return Paths.get(config.gameJar).toAbsolutePath().normalize();
    }

    public boolean hasGameJar() {
        try {
            return config.gameJar != null && !config.gameJar.trim().isEmpty() && Files.isRegularFile(gameJarPath());
        } catch (Exception e) {
            return false;
        }
    }

    public boolean isManagedJarInUse() {
        try {
            return gameJarPath().equals(AppPaths.managedJar().toAbsolutePath().normalize());
        } catch (Exception e) {
            return false;
        }
    }

    public void refreshInstalledVersion() {
        String version = "";
        String notes = "";
        if (hasGameJar()) {
            if (isManagedJarInUse() && installed.version != null && !installed.version.isEmpty()) {
                version = installed.version;
                notes = installed.notes == null ? "" : installed.notes;
            } else {
                version = Version.fromJarName(gameJarPath().getFileName().toString());
            }
        }
        installedVersion.set(version);
        installedNotes.set(notes);
    }

    public boolean updateAvailable() {
        ReleaseInfo r = latestRelease.get();
        if (r == null) return false;
        if (!hasGameJar()) return true;
        String cur = installedVersion.get();
        return cur == null || cur.isEmpty() || Version.isNewer(r.version, cur);
    }

    /** 检查更新；auto=true 时不弹错误，只在状态栏里体现失败。 */
    public void checkUpdates(boolean auto) {
        if (checking.get() || updating.get()) return;
        checking.set(true);
        updateStatus.set("正在检查更新…");
        String source = config.updateSource;
        io.submit(() -> {
            try {
                ReleaseInfo release = new UpdateChecker().check(source);
                Platform.runLater(() -> {
                    checking.set(false);
                    latestRelease.set(release);
                    if (updateAvailable()) {
                        updateStatus.set("发现新版本 v" + release.version);
                        String cur = installedVersion.get();
                        boolean safeToAuto = !hasGameJar() || (cur != null && Version.isNumeric(cur));
                        if (config.autoDownloadUpdates && safeToAuto) {
                            downloadAndInstall(release);
                        }
                    } else {
                        String cur = installedVersion.get();
                        if (cur != null && Version.isNumeric(cur) && Version.compare(cur, release.version) > 0) {
                            updateStatus.set("本地版本 v" + cur + " 领先于远端 v" + release.version);
                        } else {
                            updateStatus.set("已是最新版本 v" + release.version);
                        }
                    }
                });
            } catch (Exception e) {
                String msg = message(e);
                Platform.runLater(() -> {
                    checking.set(false);
                    String shortMsg = msg.length() > 160 ? msg.substring(0, 160) + "…" : msg;
                    updateStatus.set("检查更新失败：" + shortMsg);
                    if (!auto) errorToast.accept("检查更新失败：" + msg);
                });
            }
        });
    }

    /** 下载并安装到托管目录（game/Elysia.jar），成功后切换 gameJar 到新文件。 */
    public void downloadAndInstall(ReleaseInfo release) {
        if (release == null || updating.get()) return;
        updating.set(true);
        downloadProgress.set(-1);
        downloadDetail.set("正在连接下载服务器…");
        updateStatus.set("正在下载 v" + release.version + "…");
        io.submit(() -> {
            try {
                String sha = UpdateInstaller.install(release, AppPaths.managedJar(), (done, total) -> {
                    double frac = total > 0 ? (double) done / (double) total : -1;
                    String detail = UpdateInstaller.humanBytes(done)
                            + (total > 0 ? " / " + UpdateInstaller.humanBytes(total) : "");
                    Platform.runLater(() -> {
                        downloadProgress.set(frac);
                        downloadDetail.set(detail);
                    });
                });

                installed.version = release.version;
                installed.sha256 = sha;
                installed.notes = release.notes == null ? "" : release.notes;
                installed.sourceUrl = release.downloadUrl;
                installed.installedAt = System.currentTimeMillis();
                installed.save();

                config.gameJar = AppPaths.managedJar().toString();
                ConfigStore.save(config);

                Platform.runLater(() -> {
                    updating.set(false);
                    downloadProgress.set(-1);
                    refreshInstalledVersion();
                    updateStatus.set("已更新到 v" + release.version);
                });
            } catch (Exception e) {
                String msg = message(e);
                Platform.runLater(() -> {
                    updating.set(false);
                    downloadProgress.set(-1);
                    updateStatus.set("更新失败：" + msg);
                    errorToast.accept("更新失败：" + msg);
                });
            }
        });
    }

    /** 选中一个本地 jar（开发构建）作为启动目标，不复制、不覆盖。 */
    public void importLocalJar(Path jar) {
        if (jar == null) return;
        config.gameJar = jar.toAbsolutePath().normalize().toString();
        ConfigStore.save(config);
        refreshInstalledVersion();
        updateStatus.set("已切换到本地构建" + (installedVersion.get().isEmpty() ? "" : " v" + installedVersion.get()));
        if (latestRelease.get() != null) {
            if (updateAvailable()) updateStatus.set("已切换到本地构建" + (installedVersion.get().isEmpty() ? "" : " v" + installedVersion.get()) + "，距最新 v" + latestRelease.get().version + " 有更新");
            else updateStatus.set("已是最新版本 v" + latestRelease.get().version);
        }
    }

    // ==================================================================
    // 启动
    // ==================================================================

    public boolean isGameRunning() {
        return gameProcess != null && gameProcess.isAlive();
    }

    /** 启动游戏：必要时先刷新当前账号的 Minecraft token。 */
    public void launchGame() {
        if (launching.get() || updating.get() || isGameRunning()) return;
        launching.set(true);
        Account current = accounts.active();
        io.submit(() -> {
            try {
                Account use = current;
                if (use != null && !use.hasFreshToken(System.currentTimeMillis())) {
                    if (use.refreshToken == null || use.refreshToken.isEmpty()) {
                        throw new MicrosoftAuth.AuthException("账号登录已过期，请重新添加该账号");
                    }
                    MicrosoftAuth.Session s = auth.refresh(use.refreshToken);
                    accounts.updateTokens(use, s);
                    Platform.runLater(this::syncAccounts);
                }
                GameLauncher.LaunchResult result = GameLauncher.launch(config, use);
                Platform.runLater(() -> {
                    gameProcess = result.process();
                    lastGameLog = result.logFile();
                    launching.set(false);
                    gameRunning.set(true);
                    result.process().onExit().thenAccept(p -> Platform.runLater(() -> {
                        gameRunning.set(false);
                        if (p.exitValue() != 0) {
                            errorToast.accept("游戏异常退出（退出码 " + p.exitValue() + "）\n日志：" + result.logFile());
                        }
                    }));
                });
            } catch (Exception e) {
                String msg = message(e);
                Platform.runLater(() -> {
                    launching.set(false);
                    errorToast.accept("启动失败：" + msg);
                });
            }
        });
    }

    // ==================================================================
    // 工具
    // ==================================================================

    public Path lastGameLog() {
        return lastGameLog;
    }

    public static String message(Throwable t) {
        if (t == null) return "未知错误";
        Throwable cur = t;
        while (cur.getCause() != null && (cur instanceof java.util.concurrent.CompletionException
                || cur instanceof java.util.concurrent.ExecutionException)) {
            cur = cur.getCause();
        }
        String m = cur.getMessage();
        return m == null || m.trim().isEmpty() ? cur.getClass().getSimpleName() : m;
    }

    public void shutdown() {
        io.shutdownNow();
    }
}
