package dev.elysia.launcher.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** config.json 的读写。读取失败不会抛出到 UI，而是回退默认值。 */
public final class ConfigStore {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private ConfigStore() {
    }

    public static LauncherConfig load() {
        Path file = AppPaths.configFile();
        LauncherConfig cfg = null;
        boolean dirty = false;
        if (Files.isRegularFile(file)) {
            try {
                String json = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                cfg = GSON.fromJson(json, LauncherConfig.class);
            } catch (Exception ignored) {
                cfg = null;
            }
        }
        if (cfg == null) {
            cfg = new LauncherConfig();
            dirty = true;
        }

        if (cfg.memoryMb < 512) cfg.memoryMb = 2048;
        if (cfg.updateSource == null || cfg.updateSource.trim().isEmpty()) {
            cfg.updateSource = new LauncherConfig().updateSource;
            dirty = true;
        }
        if (cfg.jvmArgs == null) cfg.jvmArgs = "";
        if (cfg.gameArgs == null) cfg.gameArgs = "";

        if (cfg.gameDir == null || cfg.gameDir.trim().isEmpty()) {
            Path devDir = AppPaths.detectDevGameDir();
            cfg.gameDir = (devDir != null ? devDir : AppPaths.dataDir().resolve("game")).toString();
            dirty = true;
        }
        if (cfg.gameJar == null || cfg.gameJar.trim().isEmpty()) {
            Path devJar = AppPaths.detectDevJar();
            cfg.gameJar = (devJar != null ? devJar : AppPaths.managedJar()).toString();
            dirty = true;
        }
        if (cfg.javaPath == null || cfg.javaPath.trim().isEmpty()) {
            cfg.javaPath = LauncherConfig.defaultJavaPath();
            dirty = true;
        }

        if (dirty) save(cfg);
        return cfg;
    }

    public static void save(LauncherConfig cfg) {
        try {
            Path file = AppPaths.configFile();
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.write(tmp, GSON.toJson(cfg).getBytes(StandardCharsets.UTF_8));
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            System.err.println("[Launcher] 保存 config.json 失败: " + e);
        }
    }

    public static Gson gson() {
        return GSON;
    }
}
