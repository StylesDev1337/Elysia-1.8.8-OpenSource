package cc.polyfrost.oneconfig.internal.assets;

import cc.polyfrost.oneconfig.gui.OneConfigGui;
import cc.polyfrost.oneconfig.utils.color.ColorPalette;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Global OneConfig / Dynamic Island color theme.
 * <p>
 * DARK is the original dark palette. BRIGHT flips backgrounds to white/near-white,
 * text and control ink to black, and keeps the blue accent.
 */
public final class Theme {

    public enum Mode {
        DARK,
        BRIGHT
    }

    private static volatile Mode current = Mode.DARK;
    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

    private Theme() {
    }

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

    /** Re-applies the current theme to all registered color surfaces. */
    public static void apply() {
        Colors.applyTheme(current);
        ColorPalette.applyTheme();
        OneConfigGui.applyTheme();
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
