package dev.elysia.launcher.ui;

import dev.elysia.launcher.auth.Account;
import dev.elysia.launcher.core.AppPaths;
import dev.elysia.launcher.core.LauncherState;
import dev.elysia.launcher.update.ReleaseInfo;
import dev.elysia.launcher.update.UpdateInstaller;
import javafx.beans.binding.Bindings;
import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** 首页（启动）：Hero + 账号/版本/更新状态卡片 + 更新日志。 */
public final class HomeView extends ScrollPane {

    private final LauncherState state;
    private final MainWindow window;

    private final Label welcomeLabel = new Label();
    private final Label heroSub = new Label();
    private final Button playButton = new Button();
    private final ProgressBar progressBar = new ProgressBar();
    private final Label downloadDetail = new Label();
    private final VBox progressBox = new VBox(6);
    private final Button checkButton;

    private final HBox accountInfo = new HBox(12);
    private final Label versionValue = new Label();
    private final Label versionSub = new Label();
    private final Label updateValue = new Label();
    private final Label updateSub = new Label();
    private final Button updateNow = Ui.button("立即更新", "download", "btn-primary", "small-button");
    private final Label notesText = new Label();

    public HomeView(LauncherState state, MainWindow window) {
        this.state = state;
        this.window = window;
        getStyleClass().add("page-scroll");
        setFitToWidth(true);
        setHbarPolicy(ScrollBarPolicy.NEVER);
        setVbarPolicy(ScrollBarPolicy.AS_NEEDED);

        VBox page = new VBox(18);
        page.getStyleClass().add("page");

        welcomeLabel.getStyleClass().add("page-subtitle");
        VBox titleBox = new VBox(4, Ui.label("启动", "page-title"), welcomeLabel);
        checkButton = Ui.button("检查更新", "refresh", "btn-secondary");
        checkButton.disableProperty().bind(state.checking.or(state.updating));
        checkButton.textProperty().bind(Bindings.when(state.checking).then("检查中…").otherwise("检查更新"));
        checkButton.setOnAction(e -> state.checkUpdates(false));
        HBox header = new HBox(titleBox, Ui.spacer(), checkButton);
        header.setAlignment(Pos.CENTER_LEFT);

        // ---------- Hero ----------
        Label accent = Ui.label("MINECRAFT 1.8.8  ·  ELYSIA CLIENT", "hero-accent");
        Label heroTitle = Ui.label("准备好开始了吗？", "hero-title");
        heroSub.getStyleClass().add("hero-sub");
        heroSub.setWrapText(true);
        heroSub.setMaxWidth(520);

        playButton.getStyleClass().add("play-button");
        playButton.setGraphic(Icons.icon("play", 20, "#FFFFFF"));
        playButton.setGraphicTextGap(10);
        playButton.setFocusTraversable(false);
        playButton.setText("启动游戏");
        playButton.disableProperty().bind(state.updating.or(state.launching).or(state.gameRunning));
        playButton.setOnAction(e -> onPlay());
        state.updating.addListener((o, a, b) -> refreshPlayButton());
        state.launching.addListener((o, a, b) -> refreshPlayButton());
        state.gameRunning.addListener((o, a, b) -> refreshPlayButton());

        progressBar.getStyleClass().add("update-bar");
        progressBar.progressProperty().bind(state.downloadProgress);
        downloadDetail.getStyleClass().add("download-detail");
        downloadDetail.textProperty().bind(state.downloadDetail);
        progressBox.getChildren().addAll(progressBar, downloadDetail);
        progressBox.visibleProperty().bind(state.updating);
        progressBox.managedProperty().bind(state.updating);

        VBox heroLeft = new VBox(9, accent, heroTitle, heroSub, playButton, progressBox);
        heroLeft.setAlignment(Pos.CENTER_LEFT);

        StackPane orb = new StackPane(Ui.label("E", "hero-orb-letter"));
        orb.getStyleClass().add("hero-orb");
        orb.setMinSize(132, 132);
        orb.setPrefSize(132, 132);
        orb.setMaxSize(132, 132);
        HBox.setMargin(orb, new Insets(0, 10, 0, 30));

        HBox hero = new HBox(heroLeft, Ui.spacer(), orb);
        hero.getStyleClass().add("hero");
        hero.setAlignment(Pos.CENTER_LEFT);

        // ---------- 信息卡片 ----------
        VBox accountCard = makeCard("当前账号", "user");
        accountCard.getStyleClass().add("clickable-card");
        accountCard.setOnMouseClicked(e -> window.navigate("accounts"));
        accountInfo.setAlignment(Pos.CENTER_LEFT);
        accountCard.getChildren().add(accountInfo);

        VBox versionCard = makeCard("客户端版本", "bolt");
        versionValue.getStyleClass().add("card-value");
        versionSub.getStyleClass().add("card-sub");
        versionCard.getChildren().addAll(versionValue, versionSub);

        VBox updateCard = makeCard("更新状态", "download");
        updateValue.getStyleClass().add("card-value-small");
        updateValue.setWrapText(true);
        updateSub.getStyleClass().add("card-sub");
        updateSub.setWrapText(true);
        updateNow.setOnAction(e -> state.downloadAndInstall(state.latestRelease.get()));
        updateCard.getChildren().addAll(updateValue, updateSub, updateNow);

        HBox cards = new HBox(16, accountCard, versionCard, updateCard);
        for (Node c : cards.getChildren()) {
            HBox.setHgrow(c, Priority.ALWAYS);
            ((Region) c).setPrefWidth(0);
            ((Region) c).setMinHeight(132);
        }
        accountCard.setPrefWidth(1);
        versionCard.setPrefWidth(1);
        updateCard.setPrefWidth(1);

        // ---------- 更新日志 ----------
        VBox notesCard = new VBox(12);
        notesCard.getStyleClass().add("card");
        StackPane notesIcon = new StackPane(Icons.icon("bolt", 18, "#A5B4FC"));
        notesIcon.getStyleClass().add("card-icon");
        Button openFolder = Ui.button("打开游戏目录", "folder", "btn-ghost", "small-button");
        openFolder.setOnAction(e -> Ui.openPath(StatePaths.gameDir(state)));
        Button openLogs = Ui.button("打开日志目录", "folder", "btn-ghost", "small-button");
        openLogs.setOnAction(e -> Ui.openPath(AppPaths.logsDir()));
        HBox notesHeader = new HBox(10, notesIcon, Ui.label("更新日志", "section-title"), Ui.spacer(), openLogs, openFolder);
        notesHeader.setAlignment(Pos.CENTER_LEFT);
        notesText.getStyleClass().add("notes-text");
        notesText.setWrapText(true);
        notesText.setMaxWidth(Double.MAX_VALUE);
        notesCard.getChildren().addAll(notesHeader, notesText);

        page.getChildren().addAll(header, hero, cards, notesCard);
        setContent(page);

        // ---------- 监听 ----------
        state.activeAccount.addListener((o, a, b) -> refreshDynamic());
        state.accountList.addListener((ListChangeListener<Account>) c -> refreshDynamic());
        state.installedVersion.addListener((o, a, b) -> refreshDynamic());
        state.latestRelease.addListener((o, a, b) -> refreshDynamic());
        state.updateStatus.addListener((o, a, b) -> refreshDynamic());
        state.updating.addListener((o, a, b) -> refreshDynamic());
        state.checking.addListener((o, a, b) -> refreshDynamic());
        state.gameRunning.addListener((o, a, b) -> refreshDynamic());

        refreshDynamic();
        refreshPlayButton();
    }

    private VBox makeCard(String caption, String iconName) {
        StackPane icon = new StackPane(Icons.icon(iconName, 17, "#A5B4FC"));
        icon.getStyleClass().add("card-icon");
        HBox head = new HBox(9, icon, Ui.label(caption, "card-caption"));
        head.setAlignment(Pos.CENTER_LEFT);
        VBox card = new VBox(9, head);
        card.getStyleClass().add("card");
        return card;
    }

    private void onPlay() {
        if (state.updating.get() || state.launching.get() || state.isGameRunning()) return;
        if (!state.hasGameJar()) {
            ReleaseInfo r = state.latestRelease.get();
            if (r != null && state.updateAvailable()) {
                window.toast("还没有游戏文件，正在下载最新版本…", false);
                state.downloadAndInstall(r);
            } else {
                window.toast("还没有游戏文件：请先点右上角「检查更新」下载，或在设置里导入本地 JAR。", true);
            }
            return;
        }
        state.launchGame();
    }

    private void refreshPlayButton() {
        if (state.updating.get()) {
            playButton.setText("正在更新…");
        } else if (state.launching.get()) {
            playButton.setText("正在准备…");
        } else if (state.gameRunning.get()) {
            playButton.setText("游戏运行中");
        } else {
            playButton.setText("启动游戏");
        }
    }

    /** 页面重新显示/外部状态变化时调用。 */
    public void refreshDynamic() {
        Account active = state.activeAccount.get();
        welcomeLabel.setText(active != null
                ? "欢迎回来，" + active.name + "。一切就绪。"
                : "欢迎使用 Elysia Launcher。登录账号或直接离线启动。");
        heroSub.setText(active != null
                ? "已登录 " + active.name + "，一键启动客户端。"
                : "使用 Microsoft 账号登录，或直接离线启动。");

        refreshAccountInfo(active);

        boolean hasJar = state.hasGameJar();
        String ver = state.installedVersion.get();
        versionValue.setText(!hasJar ? "未安装" : (ver == null || ver.isEmpty() ? "本地构建" : "v" + ver));
        versionSub.setText(hasJar ? state.gameJarPath().getFileName().toString() : "尚未下载客户端文件");
        updateValue.setText(state.updateStatus.get());

        ReleaseInfo r = state.latestRelease.get();
        if (r != null) {
            String sub = "最新版本 v" + r.version;
            if (r.size > 0) sub += "  ·  " + UpdateInstaller.humanBytes(r.size);
            updateSub.setText(sub);
        } else {
            updateSub.setText("点击右上角「检查更新」获取最新版本");
        }

        boolean avail = state.updateAvailable() && !state.updating.get();
        updateNow.setVisible(avail);
        updateNow.setManaged(avail);

        String notes;
        if (r != null && !state.updating.get() && avail && r.notes != null && !r.notes.trim().isEmpty()) {
            notes = r.notes;
        } else if (state.installedNotes.get() != null && !state.installedNotes.get().trim().isEmpty()) {
            notes = state.installedNotes.get();
        } else if (r != null && r.notes != null && !r.notes.trim().isEmpty()) {
            notes = r.notes;
        } else {
            notes = "暂无更新说明。";
        }
        notesText.setText(notes.replace("**", "").replace("`", "").trim());
    }

    private void refreshAccountInfo(Account active) {
        StackPane avatar = Avatars.create(active, 46);
        Label name = Ui.label(active != null ? active.name : "未登录", "card-value");
        Label sub = Ui.label(active != null ? "Microsoft 账号 · 点击管理" : "离线模式 · 点击登录", "card-sub");
        VBox text = new VBox(3, name, sub);
        text.setAlignment(Pos.CENTER_LEFT);
        accountInfo.getChildren().setAll(avatar, text);
    }

    /** 小工具：避免静态导入 AppPaths 时每次 new 路径。 */
    private static final class StatePaths {
        static java.nio.file.Path gameDir(LauncherState state) {
            return java.nio.file.Paths.get(state.config.gameDir).toAbsolutePath().normalize();
        }
    }
}
