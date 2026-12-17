package dev.elysia.launcher.ui;

import dev.elysia.launcher.auth.Account;
import dev.elysia.launcher.core.AppPaths;
import javafx.application.Platform;
import javafx.geometry.Rectangle2D;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** 账号头像：从皮肤 PNG 中裁出 8x8 头部，失败时退回渐变首字母。 */
public final class Avatars {

    private static final String[] GRADIENTS = {
            "linear-gradient(to bottom right, #6D5DFB, #22D3EE)",
            "linear-gradient(to bottom right, #F472B6, #8B5CF6)",
            "linear-gradient(to bottom right, #34D399, #0EA5E9)",
            "linear-gradient(to bottom right, #F59E0B, #EF4444)",
            "linear-gradient(to bottom right, #A78BFA, #EC4899)"
    };
    private static final Map<String, Image> CACHE = new ConcurrentHashMap<>();
    private static final Set<String> FAILED = ConcurrentHashMap.newKeySet();
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NORMAL).build();

    private Avatars() {
    }

    public static StackPane create(Account account, double size) {
        StackPane box = new StackPane();
        box.setMinSize(size, size);
        box.setPrefSize(size, size);
        box.setMaxSize(size, size);
        if (account == null) {
            paintFallback(box, "?", size, 0);
            return box;
        }
        Image cached = CACHE.get(account.uuid);
        if (cached != null) {
            paintImage(box, cached, size);
            return box;
        }
        String cacheName = (account.uuid == null ? "unknown" : account.uuid.replace("-", "")) + ".png";
        Path file = AppPaths.skinCacheDir().resolve(cacheName);
        if (Files.isRegularFile(file)) {
            try {
                Image img = new Image(file.toUri().toString(), false);
                if (!img.isError() && img.getWidth() > 0) {
                    CACHE.put(account.uuid, img);
                    paintImage(box, img, size);
                    return box;
                }
            } catch (Exception ignored) {
            }
        }
        paintFallback(box, initial(account.name), size, hash(account.uuid));
        String skinUrl = account.skinUrl;
        if (skinUrl != null && !skinUrl.isEmpty() && !FAILED.contains(cacheName)) {
            Thread t = new Thread(() -> downloadSkin(account, cacheName, file, box, size), "ElysiaLauncher-Skin");
            t.setDaemon(true);
            t.start();
        }
        return box;
    }

    private static void downloadSkin(Account account, String cacheName, Path file, StackPane box, double size) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(account.skinUrl))
                    .timeout(Duration.ofSeconds(15))
                    .header("User-Agent", "ElysiaLauncher/1.0")
                    .GET().build();
            HttpResponse<InputStream> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofInputStream());
            if (resp.statusCode() != 200) {
                try {
                    resp.body().close();
                } catch (Exception ignored) {
                }
                FAILED.add(cacheName);
                return;
            }
            Path tmp = Files.createTempFile(AppPaths.skinCacheDir(), "skin-", ".png");
            try (InputStream in = resp.body()) {
                Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
            }
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception e) {
                Files.deleteIfExists(tmp);
            }
            Platform.runLater(() -> {
                try {
                    Image img = new Image(file.toUri().toString(), false);
                    if (img.isError() || img.getWidth() <= 0) return;
                    CACHE.put(account.uuid, img);
                    if (box.getScene() != null) paintImage(box, img, size);
                } catch (Exception ignored) {
                }
            });
        } catch (Exception e) {
            FAILED.add(cacheName);
        }
    }

    private static void paintFallback(StackPane box, String letter, double size, int colorIndex) {
        double radius = Math.round(size * 0.28);
        String gradient = GRADIENTS[Math.abs(colorIndex) % GRADIENTS.length];
        box.setStyle("-fx-background-color: " + gradient + "; -fx-background-radius: " + radius
                + "; -fx-border-radius: " + radius + "; -fx-border-color: rgba(255,255,255,0.18); -fx-border-width: 1;");
        Label l = new Label(letter == null || letter.isEmpty() ? "?" : letter.toUpperCase());
        l.setStyle("-fx-text-fill: white; -fx-font-weight: bold; -fx-font-size: " + Math.round(size * 0.42) + "px;");
        box.getChildren().setAll(l);
    }

    private static void paintImage(StackPane box, Image img, double size) {
        double radius = Math.round(size * 0.28);
        box.setStyle("-fx-background-radius: " + radius + "; -fx-border-radius: " + radius
                + "; -fx-border-color: rgba(255,255,255,0.18); -fx-border-width: 1;");
        ImageView view = new ImageView(img);
        view.setViewport(new Rectangle2D(8, 8, 8, 8));
        view.setFitWidth(size - 2);
        view.setFitHeight(size - 2);
        view.setSmooth(false);
        view.setPreserveRatio(false);
        Rectangle clip = new Rectangle(size - 2, size - 2);
        clip.setArcWidth(radius * 2);
        clip.setArcHeight(radius * 2);
        view.setClip(clip);
        box.getChildren().setAll(view);
    }

    private static String initial(String name) {
        if (name == null || name.isEmpty()) return "?";
        return name.substring(0, 1);
    }

    private static int hash(String s) {
        return s == null ? 0 : s.hashCode();
    }
}
