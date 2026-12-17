package dev.elysia.launcher.ui;

import dev.elysia.launcher.auth.Account;
import dev.elysia.launcher.core.LauncherState;
import javafx.animation.FadeTransition;
import javafx.animation.PauseTransition;
import javafx.animation.SequentialTransition;
import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.util.Duration;

import java.util.LinkedHashMap;
import java.util.Map;

/** 主窗口外壳：侧边栏 + 顶栏 + 三个页面 + toast。 */
public final class MainWindow {

    private final Stage stage;
    private final LauncherState state;

    private final StackPane outerRoot = new StackPane();
    private final StackPane contentHost = new StackPane();
    private final Map<String, Node> pages = new LinkedHashMap<>();
    private final Map<String, Button> navButtons = new LinkedHashMap<>();
    private final Label toast = new Label();

    private HomeView homeView;
    private AccountsView accountsView;
    private SettingsView settingsView;
    private Button sideAccountButton;
    private String currentPage = "";

    private double dragOffsetX;
    private double dragOffsetY;

    public MainWindow(Stage stage, LauncherState state) {
        this.stage = stage;
        this.state = state;
        this.state.errorToast = msg -> toast(msg, true);
        build();
    }

    public Stage stage() {
        return stage;
    }

    public LauncherState state() {
        return state;
    }

    private void build() {
        outerRoot.getStyleClass().add("scene-root");

        VBox window = new VBox();
        window.getStyleClass().add("window");
        window.setPrefSize(1160, 740);
        window.setMaxSize(1160, 740);

        HBox layout = new HBox();
        layout.setPrefHeight(740);
        layout.setMaxHeight(740);
        VBox.setVgrow(layout, Priority.ALWAYS);
        HBox.setHgrow(layout, Priority.ALWAYS);

        VBox sidebar = buildSidebar();
        VBox main = new VBox();
        main.getStyleClass().add("main-area");
        main.setPrefWidth(938);
        main.setMinWidth(600);
        HBox.setHgrow(main, Priority.ALWAYS);

        contentHost.getStyleClass().add("content-host");
        VBox.setVgrow(contentHost, Priority.ALWAYS);
        contentHost.setMinHeight(0);

        main.getChildren().addAll(buildTitleBar(), contentHost);
        layout.getChildren().addAll(sidebar, main);
        window.getChildren().add(layout);

        toast.getStyleClass().add("toast");
        toast.setOpacity(0);
        toast.setMouseTransparent(true);
        toast.setWrapText(true);
        toast.setMaxWidth(620);
        StackPane.setAlignment(toast, Pos.BOTTOM_CENTER);
        StackPane.setMargin(toast, new Insets(0, 0, 36, 0));

        outerRoot.getChildren().addAll(window, toast);

        homeView = new HomeView(state, this);
        accountsView = new AccountsView(state, this);
        settingsView = new SettingsView(state, this);
        pages.put("home", homeView);
        pages.put("accounts", accountsView);
        pages.put("settings", settingsView);
        for (Node page : pages.values()) {
            page.setVisible(false);
            page.setManaged(false);
            contentHost.getChildren().add(page);
        }

        Scene scene = new Scene(outerRoot, 1192, 772, Color.TRANSPARENT);
        var css = MainWindow.class.getResource("/dev/elysia/launcher/ui/style.css");
        if (css != null) scene.getStylesheets().add(css.toExternalForm());

        stage.initStyle(StageStyle.TRANSPARENT);
        stage.setScene(scene);
        stage.setTitle("Elysia Launcher");
        stage.setResizable(false);
        stage.setOnShown(e -> {
            state.refreshInstalledVersion();
            updateSideAccount();
        });

        state.activeAccount.addListener((obs, o, n) -> updateSideAccount());
        state.accountList.addListener((ListChangeListener<Account>) c -> updateSideAccount());
        updateSideAccount();
        navigate("home");
    }

    // ------------------------------------------------------------------

    private VBox buildSidebar() {
        VBox sidebar = new VBox();
        sidebar.getStyleClass().add("sidebar");

        StackPane logo = new StackPane(Ui.label("E", "brand-orb-letter"));
        logo.getStyleClass().add("brand-logo");
        logo.setMinSize(40, 40);
        logo.setPrefSize(40, 40);
        logo.setMaxSize(40, 40);
        Label logoLetter = (Label) logo.getChildren().get(0);
        logoLetter.setStyle("-fx-text-fill: white; -fx-font-weight: bold; -fx-font-size: 21px; -fx-font-family: \"Segoe UI\";");

        VBox brandText = new VBox(1, Ui.label("ELYSIA", "brand-title"), Ui.label("LAUNCHER · 1.8.8", "brand-sub"));
        brandText.setAlignment(Pos.CENTER_LEFT);
        HBox brand = new HBox(11, logo, brandText);
        brand.setAlignment(Pos.CENTER_LEFT);
        brand.setPadding(new Insets(0, 0, 10, 4));

        Label navCaption = Ui.label("导航", "nav-caption");
        navCaption.setPadding(new Insets(10, 0, 4, 8));

        sidebar.getChildren().addAll(brand, navCaption);
        sidebar.getChildren().add(navButton("home", "启动", "rocket"));
        sidebar.getChildren().add(navButton("accounts", "账号", "user"));
        sidebar.getChildren().add(navButton("settings", "设置", "settings"));
        sidebar.getChildren().add(Ui.spacer());

        Label caption = Ui.label("当前账号", "side-caption");
        caption.setPadding(new Insets(0, 0, 6, 4));
        sideAccountButton = new Button();
        sideAccountButton.getStyleClass().add("side-account");
        sideAccountButton.setMaxWidth(Double.MAX_VALUE);
        sideAccountButton.setFocusTraversable(false);
        sideAccountButton.setOnAction(e -> navigate("accounts"));
        sidebar.getChildren().addAll(caption, sideAccountButton);

        Label footer = Ui.label("Elysia Launcher 1.0.0", "side-footer");
        footer.setPadding(new Insets(14, 0, 0, 4));
        sidebar.getChildren().add(footer);
        return sidebar;
    }

    private Button navButton(String id, String text, String iconName) {
        Button b = new Button(text);
        b.getStyleClass().add("nav-button");
        b.setGraphic(Icons.icon(iconName, 18, "#98A6C8"));
        b.setMaxWidth(Double.MAX_VALUE);
        b.setFocusTraversable(false);
        b.setOnAction(e -> navigate(id));
        navButtons.put(id, b);
        return b;
    }

    private HBox buildTitleBar() {
        HBox bar = new HBox(4);
        bar.getStyleClass().add("titlebar");
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setMinHeight(48);
        Label label = Ui.label("MINECRAFT 1.8.8   ·   POWERED BY ELYSIA", "titlebar-label");
        Button min = Ui.iconButton("minimize", "最小化", "window-button");
        min.setOnAction(e -> stage.setIconified(true));
        Button close = Ui.iconButton("close", "关闭", "window-button", "window-close");
        close.setOnAction(e -> stage.close());
        bar.getChildren().addAll(label, Ui.spacer(), min, close);

        bar.setOnMousePressed(e -> {
            dragOffsetX = e.getScreenX() - stage.getX();
            dragOffsetY = e.getScreenY() - stage.getY();
        });
        bar.setOnMouseDragged(e -> {
            stage.setX(e.getScreenX() - dragOffsetX);
            stage.setY(e.getScreenY() - dragOffsetY);
        });
        return bar;
    }

    private void updateSideAccount() {
        if (sideAccountButton == null) return;
        Account active = state.activeAccount.get();
        StackPane avatar = Avatars.create(active, 36);
        Label name = Ui.label(active != null ? active.name : "未登录", "side-account-name");
        Label sub = Ui.label(active != null ? "Microsoft 账号" : "离线模式", "side-account-sub");
        VBox text = new VBox(2, name, sub);
        text.setAlignment(Pos.CENTER_LEFT);
        HBox graphic = new HBox(10, avatar, text);
        graphic.setAlignment(Pos.CENTER_LEFT);
        sideAccountButton.setGraphic(graphic);
        sideAccountButton.setText(null);
    }

    // ------------------------------------------------------------------

    public void navigate(String id) {
        Node target = pages.get(id);
        if (target == null) return;
        currentPage = id;
        for (Map.Entry<String, Node> e : pages.entrySet()) {
            boolean on = e.getKey().equals(id);
            e.getValue().setVisible(on);
            e.getValue().setManaged(on);
        }
        for (Map.Entry<String, Button> e : navButtons.entrySet()) {
            e.getValue().getStyleClass().remove("active");
            if (e.getKey().equals(id)) e.getValue().getStyleClass().add("active");
        }
        if (id.equals("settings")) settingsView.reloadFields();
        if (id.equals("accounts")) accountsView.refresh();
        if (id.equals("home")) homeView.refreshDynamic();
    }

    /** 设置保存或导入本地构建后刷新首页展示。 */
    public void refreshHome() {
        homeView.refreshDynamic();
    }

    public void toast(String message, boolean error) {
        if (message == null) return;
        toast.setText(message);
        toast.getStyleClass().remove("error");
        if (error) toast.getStyleClass().add("error");
        toast.setOpacity(1);
        PauseTransition hold = new PauseTransition(Duration.millis(error ? 5200 : 2800));
        FadeTransition fade = new FadeTransition(Duration.millis(260), toast);
        fade.setToValue(0);
        SequentialTransition seq = new SequentialTransition(hold, fade);
        seq.play();
    }
}
