package dev.elysia.launcher.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 轻量的版本号比较：0.1.1 / v0.1.10 / 0.2 等。 */
public final class Version {

    private static final Pattern NUMBER = Pattern.compile("\\d+");

    private Version() {
    }

    public static String normalize(String version) {
        if (version == null) return "";
        String v = version.trim();
        if (v.startsWith("v") || v.startsWith("V")) v = v.substring(1);
        return v;
    }

    /** 版本是否至少包含一个数字；GitHub 上类似 "DevBuild" 的 tag 不参与自动更新。 */
    public static boolean isNumeric(String version) {
        return version != null && NUMBER.matcher(version).find();
    }

    /** 返回负数/0/正数，表示 a 小于/等于/大于 b。 */
    public static int compare(String a, String b) {
        int[] na = numbers(a);
        int[] nb = numbers(b);
        int len = Math.max(na.length, nb.length);
        for (int i = 0; i < len; i++) {
            int x = i < na.length ? na[i] : 0;
            int y = i < nb.length ? nb[i] : 0;
            if (x != y) return Integer.compare(x, y);
        }
        return 0;
    }

    public static boolean isNewer(String candidate, String current) {
        if (candidate == null || candidate.isEmpty()) return false;
        if (current == null || current.isEmpty()) return true;
        if (!isNumeric(current)) return true;
        return compare(candidate, current) > 0;
    }

    private static int[] numbers(String version) {
        List<Integer> list = new ArrayList<>();
        if (version != null) {
            Matcher m = NUMBER.matcher(normalize(version));
            while (m.find()) {
                try {
                    list.add(Integer.parseInt(m.group()));
                } catch (NumberFormatException e) {
                    list.add(Integer.MAX_VALUE);
                }
            }
        }
        int[] out = new int[list.size()];
        for (int i = 0; i < out.length; i++) out[i] = list.get(i);
        return out;
    }

    /** 从文件名猜测版本号：Elysia0.1.1.jar -> 0.1.1；猜不到返回空串。 */
    public static String fromJarName(String fileName) {
        if (fileName == null) return "";
        String n = fileName.toLowerCase(Locale.ROOT);
        if (!n.endsWith(".jar")) return "";
        n = n.substring(0, n.length() - 4);
        if (n.startsWith("elysia")) n = n.substring("elysia".length());
        n = n.replaceFirst("^[-_ ]+", "");
        return isNumeric(n) ? normalize(n) : "";
    }
}
