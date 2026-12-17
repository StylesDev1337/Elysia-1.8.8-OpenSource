package dev.elysia.launcher.core;

/** 启动器设置，序列化到 {@code %APPDATA%/ElysiaLauncher/config.json}。 */
public class LauncherConfig {

    /** 游戏运行目录（相当于原客户端的 jars/，里面应有 versions/、assets/）。 */
    public String gameDir = "";

    /** 要启动的游戏 JAR（fat jar，主类 Start）。 */
    public String gameJar = "";

    /** Java 可执行文件；留空时使用当前运行启动器的 JDK。 */
    public String javaPath = "";

    /** 最大堆内存（MB）。 */
    public int memoryMb = 2048;

    /** JVM 参数（空白分隔，支持引号）。 */
    public String jvmArgs = "-Djava.library.path=versions/1.8.8/1.8.8-natives";

    /** 追加给 Minecraft 的参数。 */
    public String gameArgs = "";

    /** 更新源：GitHub 仓库 owner/repo，或 manifest.json 的 URL / 本地路径。 */
    public String updateSource = "StylesDev1337/Elysia-1.8.8-OpenSource";

    public boolean autoCheckUpdates = true;

    /** 检测到新版本时是否自动下载安装（false 时只在界面提示）。 */
    public boolean autoDownloadUpdates = true;

    public static String defaultJavaPath() {
        String home = System.getProperty("java.home");
        if (home != null) {
            boolean windows = System.getProperty("os.name", "").toLowerCase().contains("win");
            java.nio.file.Path exe = java.nio.file.Paths.get(home, "bin", windows ? "java.exe" : "java");
            if (java.nio.file.Files.isRegularFile(exe)) return exe.toString();
            java.nio.file.Path bin = java.nio.file.Paths.get(home, "bin", "java");
            if (java.nio.file.Files.isRegularFile(bin)) return bin.toString();
        }
        return "java";
    }
}
