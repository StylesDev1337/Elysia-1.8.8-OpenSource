import net.minecraft.client.main.Main;

import java.util.Arrays;

public class Start {
    public static void main(String[] args) {
        Main.main(concat(new String[]{
                "--version", "mcp",
                "--accessToken", "0",
                "--assetsDir", "assets",
                "--assetIndex", "1.8",
                "--userProperties", "{}"
        }, args));
    }

    public static <T> T[] concat(T[] a, T[] b) {
        T[] result = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, result, a.length, b.length);
        return result;
    }
}
