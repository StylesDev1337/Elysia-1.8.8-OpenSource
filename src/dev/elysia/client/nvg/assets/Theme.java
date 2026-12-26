package dev.elysia.client.nvg.assets;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** 自研全局色彩主题（兼容旧 OneConfig Theme 的 DARK / BRIGHT 与监听器 API）。 */
public final class Theme {

    public enum Mode {
        DARK,
        BRIGHT
    }

    private static volatile Mode current = Mode.DARK;
    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

    private Theme() {}

    public static Mode get() {
        return current;
    }

    public static boolean isBright() {
        return current == Mode.BRIGHT;
    }

    public static void set(Mode mode) {
        if (mode == null || current == mode) return;
        current = mode;
        apply();
    }

    public static void apply() {
        Colors.applyTheme(current);
        for (Runnable listener : LISTENERS) {
            try {
                listener.run();
            } catch (Throwable ignored) {
            }
        }
    }

    public static void addListener(Runnable listener) {
        if (listener != null) LISTENERS.add(listener);
    }
}
