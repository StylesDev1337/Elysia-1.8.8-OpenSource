package dev.elysia.launcher.ui;

import dev.elysia.launcher.auth.Account;
import dev.elysia.launcher.core.LauncherState;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Microsoft 设备码登录对话框。 */
public final class LoginDialog {

    private LoginDialog() {
    }

    public static void show(Stage owner, LauncherState state, Consumer<Account> onSuccess) {
        Stage stage = new Stage();
        stage.initOwner(owner);
        stage.initModality(Modality.WINDOW_MODAL);
        stage.initStyle(StageStyle.TRANSPARENT);

        AtomicBoolean cancelled = new AtomicBoolean(false);
        boolean[] closed = {false};
        String[] code = {""};
        String[] uri = {""};

        Label title = Ui.label("添加 Microsoft 账号", "dialog-title");
        Button close = Ui.iconButton("close", "关闭", "window-button");
        HBox titleRow = new HBox(title, Ui.spacer(), close);
        titleRow.setAlignment(Pos.CENTER_LEFT);

        Label desc = Ui.label("在浏览器中打开登录页面，输入下面的设备代码即可完成 Microsoft 登录。", "dialog-message");
        desc.setWrapText(true);

        Label codeCaption = Ui.label("设备代码", "card-caption");
        Label codeLabel = Ui.label("••••••••", "device-code");
        VBox codeText = new VBox(2, codeCaption, codeLabel);
        Button copy = Ui.iconButton("copy", "复制设备代码");
        copy.setOnAction(e -> {
            if (!code[0].isEmpty()) {
                Ui.copy(code[0]);
                copy.setGraphic(Icons.icon("check", 16, "#6EE7B7"));
                javafx.animation.PauseTransition pause = new javafx.animation.PauseTransition(javafx.util.Duration.seconds(1.4));
                pause.setOnFinished(ev -> copy.setGraphic(Icons.icon("copy", 16, "#9CA3C7")));
                pause.play();
            }
        });
        HBox codeBox = new HBox(10, codeText, Ui.spacer(), copy);
        codeBox.getStyleClass().add("code-box");
        codeBox.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(codeText, javafx.scene.layout.Priority.ALWAYS);

        ProgressIndicator spinner = new ProgressIndicator();
        spinner.setPrefSize(18, 18);
        spinner.setMaxSize(18, 18);
        spinner.setMinSize(18, 18);
        spinner.setStyle("-fx-progress-color: #9C8CFF;");
        Label status = Ui.label("正在获取 Microsoft 设备码…", "login-status");
        status.setWrapText(true);
        status.setMaxWidth(340);
        HBox statusRow = new HBox(10, spinner, status);
        statusRow.setAlignment(Pos.CENTER_LEFT);

        Button open = Ui.button("打开登录页面", "external", "btn-primary");
        open.setDisable(true);
        Button retry = Ui.button("重试", "refresh", "btn-secondary");
        retry.setVisible(false);
        retry.setManaged(false);
        Button cancel = Ui.button("取消", null, "btn-secondary");
        HBox actions = new HBox(10, open, retry, Ui.spacer(), cancel);
        actions.setAlignment(Pos.CENTER_LEFT);

        VBox card = new VBox(16, titleRow, desc, codeBox, statusRow, actions);
        card.getStyleClass().add("dialog-card");
        card.setPadding(new Insets(24, 26, 22, 26));
        card.setPrefWidth(470);
        card.setMaxWidth(470);

        StackPane root = new StackPane(card);
        root.setPadding(new Insets(22));
        root.setStyle("-fx-background-color: transparent;");

        Scene scene = new Scene(root, 514, 430, Color.TRANSPARENT);
        var css = LoginDialog.class.getResource("/dev/elysia/launcher/ui/style.css");
        if (css != null) scene.getStylesheets().add(css.toExternalForm());
        stage.setScene(scene);
        stage.setTitle("添加 Microsoft 账号");

        Runnable closeAction = () -> {
            cancelled.set(true);
            closed[0] = true;
            stage.close();
        };
        close.setOnAction(e -> closeAction.run());
        stage.setOnCloseRequest(e -> {
            cancelled.set(true);
            closed[0] = true;
        });

        open.setOnAction(e -> {
            if (!uri[0].isEmpty()) Ui.openUrl(uri[0]);
        });

        final double[] drag = new double[2];
        titleRow.setOnMousePressed(e -> {
            drag[0] = e.getScreenX() - stage.getX();
            drag[1] = e.getScreenY() - stage.getY();
        });
        titleRow.setOnMouseDragged(e -> {
            stage.setX(e.getScreenX() - drag[0]);
            stage.setY(e.getScreenY() - drag[1]);
        });

        Runnable start = () -> {
            code[0] = "";
            uri[0] = "";
            codeLabel.setText("••••••••");
            open.setDisable(true);
            retry.setVisible(false);
            retry.setManaged(false);
            spinner.setVisible(true);
            spinner.setManaged(true);
            status.getStyleClass().remove("error");
            status.setText("正在获取 Microsoft 设备码…");
            state.loginAsync(deviceCode -> Platform.runLater(() -> {
                if (closed[0]) return;
                code[0] = deviceCode.userCode();
                uri[0] = deviceCode.verificationUri();
                codeLabel.setText(deviceCode.userCode());
                open.setDisable(false);
                status.setText("等待你在浏览器中完成授权…（每 " + deviceCode.intervalSec() + " 秒自动检查一次）");
            }), cancelled::get, account -> {
                if (closed[0]) return;
                closed[0] = true;
                stage.close();
                onSuccess.accept(account);
            }, error -> {
                if (closed[0]) return;
                spinner.setVisible(false);
                spinner.setManaged(false);
                status.getStyleClass().add("error");
                status.setText("登录失败：" + error);
                retry.setVisible(true);
                retry.setManaged(true);
            });
        };
        retry.setOnAction(e -> start.run());
        cancel.setOnAction(e -> closeAction.run());

        stage.setOnShown(e -> Ui.centerOn(stage, owner));
        stage.show();
        start.run();
    }
}
