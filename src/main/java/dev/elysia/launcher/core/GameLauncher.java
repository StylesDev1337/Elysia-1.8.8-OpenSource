package dev.elysia.launcher.core;

import dev.elysia.launcher.auth.Account;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** 组装 java 命令行并启动游戏进程。 */
public final class GameLauncher {

    private GameLauncher() {
    }

    public record LaunchResult(Process process, Path logFile, List<String> command) {
    }

    /**
     * @param config  启动器设置
     * @param account 当前账号；为 null 时以离线方式启动（--accessToken 0）
     */
    public static LaunchResult launch(LauncherConfig config, Account account) throws IOException {
        Path gameDir = Paths.get(config.gameDir).toAbsolutePath().normalize();
        Path jar = Paths.get(config.gameJar).toAbsolutePath().normalize();
        Path java = resolveJava(config.javaPath);

        if (!Files.isDirectory(gameDir)) {
            throw new IOException("游戏目录不存在：" + gameDir);
        }
        if (!Files.isRegularFile(jar)) {
            throw new IOException("游戏 JAR 不存在：" + jar + "\n请先在首页下载最新版本，或在设置中导入本地构建。");
        }
        if (config.memoryMb < 512) {
            throw new IOException("内存设置过小（至少 512 MB）");
        }
        if (java.toString().contains("/") || java.toString().contains("\\")) {
            if (!Files.isRegularFile(java)) {
                throw new IOException("找不到 Java：" + java);
            }
        }

        List<String> cmd = new ArrayList<>();
        cmd.add(java.toString());
        cmd.add("-Xmx" + config.memoryMb + "m");
        cmd.addAll(splitArgs(config.jvmArgs));
        if (account != null) cmd.add("-Delysia.skipAccountRestore=true");
        cmd.add("-cp");
        cmd.add(jar.toString());
        cmd.add("Start");
        cmd.addAll(splitArgs(config.gameArgs));

        if (account != null) {
            cmd.add("--username");
            cmd.add(account.name);
            cmd.add("--uuid");
            cmd.add(account.uuid);
            cmd.add("--accessToken");
            cmd.add(account.accessToken);
            cmd.add("--userType");
            // 1.8.8 的 Session.Type 只认 legacy / mojang（与原游戏内 SessionSetter 保持一致）
            cmd.add("mojang");
        }

        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date());
        Path log = AppPaths.logsDir().resolve("game-" + stamp + ".log");

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(gameDir.toFile());
        pb.redirectErrorStream(true);
        pb.redirectOutput(log.toFile());
        Process process = pb.start();
        return new LaunchResult(process, log, cmd);
    }

    public static Path resolveJava(String configured) {
        if (configured == null || configured.trim().isEmpty()) {
            return Paths.get(LauncherConfig.defaultJavaPath());
        }
        String s = configured.trim();
        if ((s.startsWith("\"") && s.endsWith("\"")) && s.length() > 2) s = s.substring(1, s.length() - 1);
        return Paths.get(s).toAbsolutePath().normalize();
    }

    /** 拆参数，支持双引号和单引号（引号本身不保留）。 */
    public static List<String> splitArgs(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null || raw.trim().isEmpty()) return out;
        StringBuilder cur = new StringBuilder();
        char quote = 0;
        boolean has = false;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                } else {
                    cur.append(c);
                }
                has = true;
            } else if (c == '"' || c == '\'') {
                quote = c;
                has = true;
            } else if (Character.isWhitespace(c)) {
                if (has) {
                    out.add(cur.toString());
                    cur.setLength(0);
                    has = false;
                }
            } else {
                cur.append(c);
                has = true;
            }
        }
        if (has) out.add(cur.toString());
        return out;
    }
}
