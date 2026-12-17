package dev.elysia.launcher.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.util.Duration;

import java.awt.Desktop;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

/** 小型 UI 工具方法。 */
public final class Ui {

    private Ui() {
    }

    public static Label label(String text, String... classes) {
        Label l = new Label(text);
        for (String c : classes) l.getStyleClass().add(c);
        return l;
    }

    public static Region spacer() {
        Region r = new Region();
        HBox.setHgrow(r, Priority.ALWAYS);
        VBox.setVgrow(r, Priority.ALWAYS);
        return r;
    }

    public static Button button(String text, String iconName, String... classes) {
        Button b = new Button(text);
        for (String c : classes) b.getStyleClass().add(c);
        if (iconName != null) {
            String color = "#FFFFFF";
            for (String c : classes) {
                if (c.equals("btn-danger")) color = "#FB7185";
                else if (c.equals("btn-ghost") || c.equals("btn-secondary") || c.equals("link-button")) color = "#C7D2FE";
            }
            b.setGraphic(Icons.icon(iconName, 16, color));
            b.setGraphicTextGap(8);
        }
        b.setFocusTraversable(false);
        return b;
    }

    public static Button iconButton(String iconName, String tooltip, String... classes) {
        Button b = new Button();
        b.setGraphic(Icons.icon(iconName, 16, "#9CA3C7"));
        for (String c : classes) b.getStyleClass().add(c);
        b.getStyleClass().add("icon-button");
        if (tooltip != null) Tooltip.install(b, tooltip(tooltip));
        b.setFocusTraversable(false);
        return b;
    }

    public static Tooltip tooltip(String text) {
        Tooltip t = new Tooltip(text);
        t.setShowDelay(Duration.millis(350));
        t.getStyleClass().add("tooltip");
        return t;
    }

    /** 深色确认对话框，返回用户是否确认。 */
    public static boolean confirm(Stage owner, String title, String message, String confirmText, boolean danger) {
        AtomicBoolean result = new AtomicBoolean(false);
        Stage stage = new Stage();
        if (owner != null) {
            stage.initOwner(owner);
            stage.initModality(Modality.WINDOW_MODAL);
        } else {
            stage.initModality(Modality.APPLICATION_MODAL);
        }
        stage.initStyle(StageStyle.TRANSPARENT);

        Label titleLabel = label(title, "dialog-title");
        Label msgLabel = label(message, "dialog-message");
        msgLabel.setWrapText(true);
        msgLabel.setMaxWidth(380);
        Button cancel = button("取消", null, "btn-secondary");
        Button ok = button(confirmText, null, danger ? "btn-danger-solid" : "btn-primary");
        cancel.setOnAction(e -> stage.close());
        ok.setOnAction(e -> {
            result.set(true);
            stage.close();
        });
        Region sp = spacer();
        HBox buttons = new HBox(10, sp, cancel, ok);
        buttons.setAlignment(Pos.CENTER_RIGHT);
        buttons.setPadding(new Insets(18, 0, 0, 0));

        VBox card = new VBox(10, titleLabel, msgLabel, buttons);
        card.getStyleClass().add("dialog-card");
        card.setMaxWidth(430);
        card.setPrefWidth(430);
        card.setPadding(new Insets(24, 24, 22, 24));

        javafx.scene.layout.StackPane root = new javafx.scene.layout.StackPane(card);
        root.setPadding(new Insets(22));
        root.setStyle("-fx-background-color: transparent;");
        Scene scene = new Scene(root, 474, 250, Color.TRANSPARENT);
        var css = Ui.class.getResource("/dev/elysia/launcher/ui/style.css");
        if (css != null) scene.getStylesheets().add(css.toExternalForm());
        stage.setScene(scene);
        stage.setOnShown(e -> centerOn(stage, owner));
        stage.showAndWait();
        return result.get();
    }

    public static void centerOn(Stage stage, Stage owner) {
        if (owner != null) {
            stage.setX(owner.getX() + (owner.getWidth() - stage.getWidth()) / 2);
            stage.setY(owner.getY() + (owner.getHeight() - stage.getHeight()) / 2);
        } else {
            stage.centerOnScreen();
        }
    }

    public static void openUrl(String url) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(java.net.URI.create(url));
                return;
            }
        } catch (Exception ignored) {
        }
        try {
            new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url).start();
        } catch (Exception e) {
            System.err.println("[Launcher] 无法打开链接: " + url + " (" + e + ")");
        }
    }

    public static void openPath(Path path) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                Desktop.getDesktop().open(path.toFile());
                return;
            }
        } catch (Exception ignored) {
        }
        try {
            new ProcessBuilder("explorer.exe", path.toAbsolutePath().toString()).start();
        } catch (Exception e) {
            System.err.println("[Launcher] 无法打开路径: " + path + " (" + e + ")");
        }
    }

    public static void copy(String text) {
        ClipboardContent content = new ClipboardContent();
        content.putString(text == null ? "" : text);
        Clipboard.getSystemClipboard().setContent(content);
    }

    public static Node icon(String name, double size, String color) {
        return Icons.icon(name, size, color);
    }
}
