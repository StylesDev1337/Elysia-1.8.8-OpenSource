import net.minecraft.client.main.Main;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class Start {

    /**
     * 启动器（ElysiaLauncher）会以命令行参数传入自己的账号会话：
     * {@code --username --uuid --accessToken --userType}。
     * 这里只在参数里没有对应项时才补默认值，避免默认的 {@code --accessToken 0}
     * 覆盖启动器传入的正版 token。
     */
    private static final String[] DEFAULTS = {
            "--version", "mcp",
            "--accessToken", "0",
            "--assetsDir", "assets",
            "--assetIndex", "1.8",
            "--userProperties", "{}"
    };

    public static void main(String[] args) {
        List<String> merged = new ArrayList<>();
        for (int i = 0; i < DEFAULTS.length; i += 2) {
            if (!hasOption(args, DEFAULTS[i])) {
                merged.add(DEFAULTS[i]);
                merged.add(DEFAULTS[i + 1]);
            }
        }
        if (args != null) merged.addAll(Arrays.asList(args));
        Main.main(merged.toArray(new String[0]));
    }

    private static boolean hasOption(String[] args, String name) {
        if (args == null) return false;
        for (String a : args) {
            if (name.equals(a) || a.startsWith(name + "=")) return true;
        }
        return false;
    }

    public static <T> T[] concat(T[] a, T[] b) {
        T[] result = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, result, a.length, b.length);
        return result;
    }
}
