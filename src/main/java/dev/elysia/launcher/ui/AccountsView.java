package dev.elysia.launcher.ui;

import dev.elysia.launcher.auth.Account;
import dev.elysia.launcher.core.AppPaths;
import dev.elysia.launcher.core.LauncherState;
import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 账号管理页：账号卡片列表 + 添加微软账号（设备码）。 */
public final class AccountsView extends ScrollPane {

    private final LauncherState state;
    private final MainWindow window;
    private final VBox listBox = new VBox(12);

    public AccountsView(LauncherState state, MainWindow window) {
        this.state = state;
        this.window = window;
        getStyleClass().add("page-scroll");
        setFitToWidth(true);
        setHbarPolicy(ScrollBarPolicy.NEVER);
        setVbarPolicy(ScrollBarPolicy.AS_NEEDED);

        VBox page = new VBox(16);
        page.getStyleClass().add("page");

        VBox titleBox = new VBox(4, Ui.label("账号管理", "page-title"),
                Ui.label("管理你的 Microsoft 账号，正版会话会直接传给游戏。", "page-subtitle"));
        Button add = Ui.button("添加账号", "plus", "btn-primary");
        add.setOnAction(e -> openLogin());
        HBox header = new HBox(titleBox, Ui.spacer(), add);
        header.setAlignment(Pos.CENTER_LEFT);

        StackPane infoIcon = new StackPane(Icons.icon("info", 16, "#B5C1FF"));
        Label noticeText = Ui.label("登录采用 Microsoft 设备码流程，密码不会经过启动器；令牌只保存在本机。", "notice-text");
        noticeText.setWrapText(true);
        HBox notice = new HBox(9, infoIcon, noticeText);
        notice.getStyleClass().add("notice");
        notice.setAlignment(Pos.CENTER_LEFT);

        Label footnote = Ui.label("账号数据：" + AppPaths.accountsFile(), "footnote");
        footnote.setWrapText(true);

        page.getChildren().addAll(header, notice, listBox, footnote);
        setContent(page);

        state.accountList.addListener((ListChangeListener<Account>) c -> rebuild());
        state.activeAccount.addListener((o, a, b) -> rebuild());
        rebuild();
    }

    private void openLogin() {
        LoginDialog.show(window.stage(), state, account -> {
            window.toast("已添加账号 " + account.name, false);
            rebuild();
        });
    }

    public void refresh() {
        rebuild();
    }

    private void rebuild() {
        listBox.getChildren().clear();
        if (state.accountList.isEmpty()) {
            listBox.getChildren().add(buildEmpty());
            return;
        }
        Account active = state.activeAccount.get();
        for (Account a : state.accountList) {
            listBox.getChildren().add(buildAccountCard(a, active != null && a.uuid.equalsIgnoreCase(active.uuid)));
        }
    }

    private VBox buildEmpty() {
        StackPane iconCircle = new StackPane(Icons.icon("user", 30, "#B9C4FF"));
        iconCircle.getStyleClass().add("empty-icon");
        Label title = Ui.label("还没有账号", "empty-title");
        Label sub = Ui.label("添加一个 Microsoft 账号来同步正版会话。\n不登录也可以离线启动游戏。", "empty-sub");
        sub.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        Button add = Ui.button("添加 Microsoft 账号", "plus", "btn-primary");
        add.setOnAction(e -> openLogin());
        VBox box = new VBox(12, iconCircle, title, sub, add);
        box.getStyleClass().add("empty-state");
        box.setAlignment(Pos.CENTER);
        VBox.setMargin(add, new Insets(6, 0, 0, 0));
        return box;
    }

    private HBox buildAccountCard(Account a, boolean active) {
        StackPane avatar = Avatars.create(a, 52);
        Label name = Ui.label(a.name == null || a.name.isEmpty() ? "(未命名)" : a.name, "account-name");
        HBox nameRow = new HBox(9, name);
        nameRow.setAlignment(Pos.CENTER_LEFT);
        if (active) {
            nameRow.getChildren().add(Ui.label("当前账号", "badge-active"));
        }

        Label uuid = Ui.label("UUID  " + (a.uuid == null ? "" : a.uuid), "account-uuid");
        boolean fresh = a.hasFreshToken(System.currentTimeMillis());
        Label status = new Label();
        status.getStyleClass().add("account-status");
        if (fresh) {
            String when = new SimpleDateFormat("MM-dd HH:mm", Locale.ROOT)
                    .format(new Date(a.accessTokenExpiresAt));
            status.setText("● 会话有效 · 至 " + when);
        } else if (a.refreshToken != null && !a.refreshToken.isEmpty()) {
            status.getStyleClass().add("expired");
            status.setText("● 会话即将过期 · 启动时会自动刷新");
        } else {
            status.getStyleClass().add("expired");
            status.setText("● 需要重新登录");
        }

        VBox info = new VBox(4, nameRow, uuid, status);
        info.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(info, Priority.ALWAYS);

        HBox actions = new HBox(4);
        actions.setAlignment(Pos.CENTER_RIGHT);
        if (!active) {
            Button use = Ui.button("设为当前", "check", "btn-secondary", "small-button");
            use.setOnAction(e -> {
                state.setActiveAccount(a);
                window.toast("已切换到账号 " + a.name, false);
                rebuild();
            });
            actions.getChildren().add(use);
        }
        Button refresh = Ui.button("刷新", "refresh", "btn-ghost", "small-button");
        refresh.setOnAction(e -> {
            refresh.setDisable(true);
            state.refreshAccountAsync(a,
                    () -> {
                        window.toast("已刷新 " + a.name + " 的会话", false);
                        rebuild();
                    },
                    err -> {
                        refresh.setDisable(false);
                        window.toast("刷新失败：" + err, true);
                    });
        });
        Button delete = Ui.button("删除", "trash", "btn-danger", "small-button");
        delete.setOnAction(e -> {
            boolean ok = Ui.confirm(window.stage(), "删除账号",
                    "确定要删除账号「" + a.name + "」吗？\n本机保存的登录令牌会一并删除，需要时可以重新添加。",
                    "删除账号", true);
            if (ok) {
                state.removeAccount(a);
                window.toast("已删除账号 " + a.name, false);
                rebuild();
            }
        });
        actions.getChildren().addAll(refresh, delete);

        HBox card = new HBox(14, avatar, info, actions);
        card.setAlignment(Pos.CENTER_LEFT);
        card.getStyleClass().add("account-card");
        if (active) card.getStyleClass().add("active");
        return card;
    }
}
