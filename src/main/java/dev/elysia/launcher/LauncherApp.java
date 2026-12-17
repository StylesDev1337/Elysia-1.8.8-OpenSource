package dev.elysia.launcher;

import dev.elysia.launcher.core.AppPaths;
import dev.elysia.launcher.core.LauncherState;
import dev.elysia.launcher.core.Tls;
import dev.elysia.launcher.ui.MainWindow;
import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.embed.swing.SwingFXUtils;
import javafx.scene.image.WritableImage;
import javafx.stage.Stage;
import javafx.util.Duration;

import javax.imageio.ImageIO;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** Elysia Launcher 入口。 */
public class LauncherApp extends Application {

    private LauncherState state;
    private MainWindow window;

    @Override
    public void start(Stage stage) {
        Tls.installSystemTrust();
        AppPaths.init();
        state = new LauncherState();
        window = new MainWindow(stage, state);
        stage.centerOnScreen();
        stage.show();

        String page = System.getProperty("elysia.launcher.page");
        if (page != null && !page.trim().isEmpty()) window.navigate(page.trim());

        // 启动后稍等界面稳定再检查更新（不阻塞 UI）
        if (state.config.autoCheckUpdates) {
            PauseTransition delay = new PauseTransition(Duration.millis(700));
            delay.setOnFinished(e -> state.checkUpdates(true));
            delay.play();
        }

        // 开发/截图模式：-Delysia.launcher.screenshot=xx.png，渲染完成后保存截图并退出
        String screenshot = System.getProperty("elysia.launcher.screenshot");
        if (screenshot != null && !screenshot.trim().isEmpty()) {
            long delayMs = 3200L;
            try {
                String d = System.getProperty("elysia.launcher.screenshot.delay");
                if (d != null && !d.trim().isEmpty()) delayMs = Long.parseLong(d.trim());
            } catch (Exception ignored) {
            }
            PauseTransition wait = new PauseTransition(Duration.millis(delayMs));
            wait.setOnFinished(e -> {
                try {
                    WritableImage image = stage.getScene().snapshot(null);
                    Path out = Paths.get(screenshot.trim()).toAbsolutePath();
                    if (out.getParent() != null) Files.createDirectories(out.getParent());
                    ImageIO.write(SwingFXUtils.fromFXImage(image, null), "png", out.toFile());
                    System.out.println("[Launcher] screenshot -> " + out);
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
                Platform.exit();
            });
            wait.play();
        }
    }

    @Override
    public void stop() {
        if (state != null) state.shutdown();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
