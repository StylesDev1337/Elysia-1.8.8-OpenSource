package dev.elysia.launcher.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** 启动器下载并安装的客户端版本信息（game/installed.json）。 */
public class InstalledState {

    public String version = "";
    public String sha256 = "";
    public String notes = "";
    public String sourceUrl = "";
    public long installedAt = 0L;

    public static InstalledState load() {
        Path file = AppPaths.stateFile();
        if (!Files.isRegularFile(file)) return new InstalledState();
        try {
            String json = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            InstalledState s = ConfigStore.gson().fromJson(json, InstalledState.class);
            return s == null ? new InstalledState() : s;
        } catch (Exception e) {
            return new InstalledState();
        }
    }

    public void save() {
        try {
            Path file = AppPaths.stateFile();
            if (file.getParent() != null) Files.createDirectories(file.getParent());
            Files.write(file, ConfigStore.gson().toJson(this).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            System.err.println("[Launcher] 保存 installed.json 失败: " + e);
        }
    }
}
