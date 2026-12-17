package dev.elysia.launcher.ui;

import dev.elysia.launcher.core.LauncherState;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** 设置页：游戏路径、Java/内存、更新源。 */
public final class SettingsView extends ScrollPane {

    private final LauncherState state;
    private final MainWindow window;

    private final TextField gameDirField = new TextField();
    private final TextField gameJarField = new TextField();
    private final TextField javaField = new TextField();
    private final TextField jvmArgsField = new TextField();
    private final TextField gameArgsField = new TextField();
    private final TextField updateSourceField = new TextField();
    private final Spinner<Integer> memorySpinner = new Spinner<>();
    private final CheckBox autoCheckBox = new CheckBox("启动时自动检查更新");
    private final CheckBox autoDownloadBox = new CheckBox("检测到新版本时自动下载并安装");

    public SettingsView(LauncherState state, MainWindow window) {
        this.state = state;
        this.window = window;
        getStyleClass().add("page-scroll");
        setFitToWidth(true);
        setHbarPolicy(ScrollBarPolicy.NEVER);
        setVbarPolicy(ScrollBarPolicy.AS_NEEDED);

        VBox page = new VBox(16);
        page.getStyleClass().add("page");

        VBox titleBox = new VBox(4, Ui.label("设置", "page-title"),
                Ui.label("游戏目录、Java 与更新源。修改后点击「保存设置」。", "page-subtitle"));

        // ---------- 游戏与 Java ----------
        VBox gameCard = new VBox(16);
        gameCard.getStyleClass().add("card");
        gameCard.getChildren().add(sectionTitle("folderOpen", "游戏与 Java"));

        gameDirField.setPromptText("例如 D:\\ModDeveloper\\Elysia-1.8.8\\jars");
        Button browseDir = Ui.button("浏览", "folder", "btn-secondary", "small-button");
        browseDir.setOnAction(e -> chooseDirectory(gameDirField));
        gameCard.getChildren().add(field("游戏运行目录", "等同于原客户端的 jars/，里面应有 versions/ 与 assets/。",
                withBrowse(gameDirField, browseDir)));

        gameJarField.setPromptText("fat jar 的路径，主类为 Start");
        Button browseJar = Ui.button("浏览", "folder", "btn-secondary", "small-button");
        browseJar.setOnAction(e -> chooseJar(gameJarField, "选择游戏 JAR"));
        Button importLocal = Ui.button("导入本地构建", "download", "btn-secondary", "small-button");
        importLocal.setOnAction(e -> chooseJarAndImport());
        gameCard.getChildren().add(field("游戏 JAR", "可以指向 build/libs/Elysia*.jar 开发构建，也可以是启动器下载的版本。",
                withBrowse(gameJarField, browseJar, importLocal)));

        javaField.setPromptText("java.exe 的完整路径；留空使用启动器自带的 JDK");
        Button browseJava = Ui.button("浏览", "folder", "btn-secondary", "small-button");
        browseJava.setOnAction(e -> chooseJava(javaField));
        gameCard.getChildren().add(field("Java 可执行文件", "用于启动 Minecraft 进程。当前环境是 JDK 21（编译目标 Java 8）。",
                withBrowse(javaField, browseJava)));

        // ---------- 启动参数 ----------
        VBox launchCard = new VBox(16);
        launchCard.getStyleClass().add("card");
        launchCard.getChildren().add(sectionTitle("rocket", "启动参数"));

        SpinnerValueFactory.IntegerSpinnerValueFactory memFactory =
                new SpinnerValueFactory.IntegerSpinnerValueFactory(512, 16384, 2048, 256);
        memorySpinner.setValueFactory(memFactory);
        memorySpinner.setEditable(false);
        memorySpinner.setPrefWidth(160);
        Label mb = Ui.label("MB（建议 2048 ~ 4096）", "field-desc");
        HBox memRow = new HBox(10, memorySpinner, mb);
        memRow.setAlignment(Pos.CENTER_LEFT);
        launchCard.getChildren().add(field("内存上限（-Xmx）", "只影响 Minecraft 进程，不影响启动器本身。", memRow));

        jvmArgsField.setPromptText("-Djava.library.path=versions/1.8.8/1.8.8-natives");
        launchCard.getChildren().add(field("JVM 参数", "空白分隔，支持双引号。默认的 natives 路径相对游戏运行目录。",
                withBrowse(jvmArgsField, null)));

        gameArgsField.setPromptText("例如 --server mc.example.com --port 25565 --fullscreen");
        launchCard.getChildren().add(field("游戏参数", "追加给 Minecraft 的参数；账号会话参数由启动器自动添加。",
                withBrowse(gameArgsField, null)));

        // ---------- 更新 ----------
        VBox updateCard = new VBox(16);
        updateCard.getStyleClass().add("card");
        updateCard.getChildren().add(sectionTitle("refresh", "更新"));

        updateSourceField.setPromptText("owner/repo 或 manifest.json 的 URL / 本地路径");
        updateCard.getChildren().add(field("更新源",
                "GitHub 仓库 owner/repo（读取 Releases 里最新的 Elysia.jar），或 manifest.json 的 URL / 本地文件。",
                withBrowse(updateSourceField, null)));

        autoCheckBox.setSelected(true);
        autoDownloadBox.setSelected(true);
        VBox checks = new VBox(10, autoCheckBox, autoDownloadBox);
        updateCard.getChildren().add(checks);

        // ---------- 底部按钮 ----------
        Button save = Ui.button("保存设置", "check", "btn-primary");
        save.setOnAction(e -> saveSettings());
        Button checkNow = Ui.button("立即检查更新", "refresh", "btn-secondary");
        checkNow.disableProperty().bind(state.checking.or(state.updating));
        checkNow.setOnAction(e -> {
            saveSettingsQuiet();
            state.checkUpdates(false);
        });
        HBox footer = new HBox(10, save, checkNow, Ui.spacer());
        footer.getStyleClass().add("settings-footer");
        footer.setAlignment(Pos.CENTER_LEFT);

        page.getChildren().addAll(titleBox, gameCard, launchCard, updateCard, footer);
        setContent(page);

        reloadFields();
    }

    private Node sectionTitle(String iconName, String text) {
        HBox row = new HBox(9, Icons.icon(iconName, 17, "#A5B4FC"), Ui.label(text, "section-title"));
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private VBox field(String label, String desc, Node control) {
        Label l = Ui.label(label, "field-label");
        Label d = Ui.label(desc, "field-desc");
        d.setWrapText(true);
        VBox box = new VBox(5, l, d, control);
        return box;
    }

    private HBox withBrowse(TextField field, Node... trailing) {
        HBox.setHgrow(field, Priority.ALWAYS);
        field.setMaxWidth(Double.MAX_VALUE);
        HBox row = new HBox(8);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getChildren().add(field);
        if (trailing != null) {
            for (Node n : trailing) if (n != null) row.getChildren().add(n);
        }
        return row;
    }

    public void reloadFields() {
        gameDirField.setText(state.config.gameDir == null ? "" : state.config.gameDir);
        gameJarField.setText(state.config.gameJar == null ? "" : state.config.gameJar);
        javaField.setText(state.config.javaPath == null ? "" : state.config.javaPath);
        jvmArgsField.setText(state.config.jvmArgs == null ? "" : state.config.jvmArgs);
        gameArgsField.setText(state.config.gameArgs == null ? "" : state.config.gameArgs);
        updateSourceField.setText(state.config.updateSource == null ? "" : state.config.updateSource);
        int mem = state.config.memoryMb;
        if (mem < 512) mem = 2048;
        if (mem > 16384) mem = 16384;
        memorySpinner.getValueFactory().setValue(mem);
        autoCheckBox.setSelected(state.config.autoCheckUpdates);
        autoDownloadBox.setSelected(state.config.autoDownloadUpdates);
    }

    private void chooseDirectory(TextField target) {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("选择游戏运行目录（jars/）");
        File initial = initialDir(target.getText());
        if (initial != null) chooser.setInitialDirectory(initial);
        File dir = chooser.showDialog(window.stage());
        if (dir != null) target.setText(dir.getAbsolutePath());
    }

    private void chooseJar(TextField target, String title) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(title);
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("JAR 文件", "*.jar"));
        File initial = initialJarDir(target.getText());
        if (initial != null) chooser.setInitialDirectory(initial);
        File f = chooser.showOpenDialog(window.stage());
        if (f != null) target.setText(f.getAbsolutePath());
    }

    private void chooseJava(TextField target) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("选择 java.exe");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Java 可执行文件", "java.exe", "java", "javaw.exe"));
        File initial = initialJarDir(target.getText());
        if (initial != null) chooser.setInitialDirectory(initial);
        File f = chooser.showOpenDialog(window.stage());
        if (f != null) target.setText(f.getAbsolutePath());
    }

    private void chooseJarAndImport() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("导入本地构建");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("JAR 文件", "*.jar"));
        File initial = initialJarDir(state.config.gameJar);
        if (initial != null) chooser.setInitialDirectory(initial);
        File f = chooser.showOpenDialog(window.stage());
        if (f == null) return;
        state.importLocalJar(f.toPath());
        reloadFields();
        window.refreshHome();
        window.toast("已切换到本地构建：" + f.getName(), false);
    }

    private static File initialDir(String path) {
        try {
            if (path != null && !path.trim().isEmpty()) {
                Path p = Paths.get(path.trim());
                if (Files.isDirectory(p)) return p.toFile();
                if (p.getParent() != null && Files.isDirectory(p.getParent())) return p.getParent().toFile();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static File initialJarDir(String path) {
        return initialDir(path);
    }

    private void saveSettingsQuiet() {
        applyFields();
        state.saveConfig();
        state.refreshInstalledVersion();
    }

    private void saveSettings() {
        String oldSource = state.config.updateSource;
        applyFields();
        state.saveConfig();
        state.refreshInstalledVersion();
        window.refreshHome();
        window.toast("设置已保存", false);
        if (updateSourceField.getText() != null && !updateSourceField.getText().trim().equals(oldSource)) {
            state.updateStatus.set("更新源已更改，正在检查…");
            state.checkUpdates(false);
        }
    }

    private void applyFields() {
        state.config.gameDir = text(gameDirField);
        state.config.gameJar = text(gameJarField);
        state.config.javaPath = text(javaField);
        state.config.jvmArgs = text(jvmArgsField);
        state.config.gameArgs = text(gameArgsField);
        state.config.updateSource = text(updateSourceField);
        Integer mem = memorySpinner.getValue();
        state.config.memoryMb = mem == null ? 2048 : mem;
        state.config.autoCheckUpdates = autoCheckBox.isSelected();
        state.config.autoDownloadUpdates = autoDownloadBox.isSelected();
    }

    private static String text(TextField f) {
        return f.getText() == null ? "" : f.getText().trim();
    }
}
