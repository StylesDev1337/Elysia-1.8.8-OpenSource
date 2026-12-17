package dev.elysia.launcher.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * 启动器使用的所有本地路径。
 *
 * <p>数据目录默认在 {@code %APPDATA%/ElysiaLauncher}，可用系统属性
 * {@code -Delysia.launcher.home=...} 覆盖（截图/测试时会用到）。</p>
 */
public final class AppPaths {

    private static Path dataDir;
    private static Path configFile;
    private static Path accountsFile;
    private static Path stateFile;
    private static Path managedJar;
    private static Path skinCacheDir;
    private static Path logsDir;

    private AppPaths() {
    }

    /** 在创建任何界面/读取配置之前调用一次。 */
    public static synchronized void init() {
        if (dataDir != null) return;

        String override = System.getProperty("elysia.launcher.home");
        Path dir;
        if (override != null && !override.trim().isEmpty()) {
            dir = Paths.get(override.trim());
        } else {
            String appData = System.getenv("APPDATA");
            if (appData != null && !appData.trim().isEmpty()) {
                dir = Paths.get(appData, "ElysiaLauncher");
            } else {
                dir = Paths.get(System.getProperty("user.home"), ".elysia-launcher");
            }
        }

        dataDir = dir.toAbsolutePath().normalize();
        configFile = dataDir.resolve("config.json");
        accountsFile = dataDir.resolve("accounts.json");
        stateFile = dataDir.resolve("game").resolve("installed.json");
        managedJar = dataDir.resolve("game").resolve("Elysia.jar");
        skinCacheDir = dataDir.resolve("cache").resolve("skins");
        logsDir = dataDir.resolve("logs");

        try {
            Files.createDirectories(dataDir);
            Files.createDirectories(dataDir.resolve("game"));
            Files.createDirectories(skinCacheDir);
            Files.createDirectories(logsDir);
        } catch (IOException e) {
            throw new IllegalStateException("无法创建启动器数据目录: " + dataDir, e);
        }
    }

    public static Path dataDir() {
        init();
        return dataDir;
    }

    public static Path configFile() {
        init();
        return configFile;
    }

    public static Path accountsFile() {
        init();
        return accountsFile;
    }

    public static Path stateFile() {
        init();
        return stateFile;
    }

    public static Path managedJar() {
        init();
        return managedJar;
    }

    public static Path skinCacheDir() {
        init();
        return skinCacheDir;
    }

    public static Path logsDir() {
        init();
        return logsDir;
    }

    /**
     * 在启动器工程目录及其父目录里寻找 Elysia 游戏仓库，并返回其 {@code jars/} 运行目录。
     * 找不到时返回 {@code null}。
     */
    public static Path detectDevGameDir() {
        for (Path base : candidateBases()) {
            Path jars = base.resolve("Elysia-1.8.8").resolve("jars");
            if (Files.isDirectory(jars.resolve("versions"))) return jars;
            Path alt = base.resolve("jars");
            if (Files.isDirectory(alt.resolve("versions"))) return alt;
        }
        return null;
    }

    /** 寻找本地 Elysia 开发构建（{@code build/libs/Elysia*.jar}），取最新的一份。 */
    public static Path detectDevJar() {
        Path best = null;
        long bestTime = 0L;
        for (Path base : candidateBases()) {
            Path libs = base.resolve("Elysia-1.8.8").resolve("build").resolve("libs");
            if (!Files.isDirectory(libs)) continue;
            try (Stream<Path> stream = Files.list(libs)) {
                List<Path> candidates = new ArrayList<>();
                stream.filter(Files::isRegularFile).forEach(candidates::add);
                for (Path p : candidates) {
                    String name = p.getFileName().toString();
                    String lower = name.toLowerCase();
                    if (!lower.endsWith(".jar") || !lower.startsWith("elysia")) continue;
                    try {
                        long t = Files.getLastModifiedTime(p).toMillis();
                        if (t > bestTime) {
                            best = p;
                            bestTime = t;
                        }
                    } catch (IOException ignored) {
                    }
                }
            } catch (IOException ignored) {
            }
        }
        return best;
    }

    private static List<Path> candidateBases() {
        List<Path> bases = new ArrayList<>();
        Path cwd = Paths.get("").toAbsolutePath().normalize();
        Path p = cwd;
        for (int i = 0; i < 4 && p != null; i++) {
            if (!bases.contains(p)) bases.add(p);
            p = p.getParent();
        }
        return bases;
    }

    /** 把父路径下的所有父目录也用上（供其他工具类按需使用）。 */
    public static void deleteTree(Path root) throws IOException {
        if (root == null || !Files.exists(root)) return;
        try (Stream<Path> walk = Files.walk(root)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                }
            });
        }
    }
}
