package dev.elysia.client.command;

import org.lwjgl.input.Keyboard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 把用户输入的键名（"RShift" / "space" / "f5" / "lmb" / "42"）解析成 LWJGL keycode。
 *
 * <p>键盘键直接用 {@link Keyboard} 的常量；鼠标键约定为 {@code -100 - button}
 * （左键 -100、右键 -99、中键 -98、侧键 -97/-96）。</p>
 */
public final class KeyParser {

    private KeyParser() {}

    /** 别名表：小写 -> LWJGL keycode */
    private static final Map<String, Integer> ALIASES = new HashMap<>();

    static {
        // 解绑：keycode 0 表示未绑定
        ALIASES.put("none", 0);
        ALIASES.put("unbind", 0);
        ALIASES.put("clear", 0);

        // 数字键 0-9
        for (int i = 0; i <= 9; i++) {
            ALIASES.put(String.valueOf(i), Keyboard.KEY_0 + i);
            ALIASES.put("numpad" + i, Keyboard.KEY_NUMPAD0 + i);
        }

        // 字母 A-Z
        for (char c = 'A'; c <= 'Z'; c++) {
            int key = 0;
            try {
                key = Keyboard.class.getField("KEY_" + c)
                        .getInt(null);
            } catch (IllegalAccessException e) {
                throw new RuntimeException(e);
            } catch (NoSuchFieldException e) {
                throw new RuntimeException(e);
            }
            ALIASES.put(String.valueOf(c).toLowerCase(Locale.ROOT), key);
        }

        // 功能键 F1-F12
        for (int i = 1; i <= 12; i++) {
            ALIASES.put("f" + i, Keyboard.KEY_F1 + (i - 1));
        }

        // 修饰键
        ALIASES.put("shift", Keyboard.KEY_LSHIFT);
        ALIASES.put("lshift", Keyboard.KEY_LSHIFT);
        ALIASES.put("rshift", Keyboard.KEY_RSHIFT);
        ALIASES.put("ctrl", Keyboard.KEY_LCONTROL);
        ALIASES.put("control", Keyboard.KEY_LCONTROL);
        ALIASES.put("lctrl", Keyboard.KEY_LCONTROL);
        ALIASES.put("rctrl", Keyboard.KEY_RCONTROL);
        ALIASES.put("alt", Keyboard.KEY_LMENU);
        ALIASES.put("lalt", Keyboard.KEY_LMENU);
        ALIASES.put("ralt", Keyboard.KEY_RMENU);
        ALIASES.put("meta", Keyboard.KEY_LMETA);
        ALIASES.put("super", Keyboard.KEY_LMETA);
        ALIASES.put("win", Keyboard.KEY_LMETA);

        // 常用特殊键
        ALIASES.put("space", Keyboard.KEY_SPACE);
        ALIASES.put("tab", Keyboard.KEY_TAB);
        ALIASES.put("enter", Keyboard.KEY_RETURN);
        ALIASES.put("return", Keyboard.KEY_RETURN);
        ALIASES.put("backspace", Keyboard.KEY_BACK);
        ALIASES.put("escape", Keyboard.KEY_ESCAPE);
        ALIASES.put("esc", Keyboard.KEY_ESCAPE);
        ALIASES.put("delete", Keyboard.KEY_DELETE);
        ALIASES.put("insert", Keyboard.KEY_INSERT);
        ALIASES.put("home", Keyboard.KEY_HOME);
        ALIASES.put("end", Keyboard.KEY_END);
        ALIASES.put("pageup", Keyboard.KEY_PRIOR);
        ALIASES.put("pgup", Keyboard.KEY_PRIOR);
        ALIASES.put("pagedown", Keyboard.KEY_NEXT);
        ALIASES.put("pgdn", Keyboard.KEY_NEXT);
        ALIASES.put("up", Keyboard.KEY_UP);
        ALIASES.put("down", Keyboard.KEY_DOWN);
        ALIASES.put("left", Keyboard.KEY_LEFT);
        ALIASES.put("right", Keyboard.KEY_RIGHT);

        // 符号键
        ALIASES.put("minus", Keyboard.KEY_MINUS);
        ALIASES.put("equals", Keyboard.KEY_EQUALS);
        ALIASES.put("bracketleft", Keyboard.KEY_LBRACKET);
        ALIASES.put("bracketright", Keyboard.KEY_RBRACKET);
        ALIASES.put("backslash", Keyboard.KEY_BACKSLASH);
        ALIASES.put("semicolon", Keyboard.KEY_SEMICOLON);
        ALIASES.put("apostrophe", Keyboard.KEY_APOSTROPHE);
        ALIASES.put("grave", Keyboard.KEY_GRAVE);
        ALIASES.put("comma", Keyboard.KEY_COMMA);
        ALIASES.put("period", Keyboard.KEY_PERIOD);
        ALIASES.put("slash", Keyboard.KEY_SLASH);
        ALIASES.put("`", Keyboard.KEY_GRAVE);
        ALIASES.put("-", Keyboard.KEY_MINUS);
        ALIASES.put("=", Keyboard.KEY_EQUALS);
        ALIASES.put("[", Keyboard.KEY_LBRACKET);
        ALIASES.put("]", Keyboard.KEY_RBRACKET);
        ALIASES.put("\\", Keyboard.KEY_BACKSLASH);
        ALIASES.put(";", Keyboard.KEY_SEMICOLON);
        ALIASES.put("'", Keyboard.KEY_APOSTROPHE);
        ALIASES.put(",", Keyboard.KEY_COMMA);
        ALIASES.put(".", Keyboard.KEY_PERIOD);
        ALIASES.put("/", Keyboard.KEY_SLASH);

        // 鼠标（约定：-100 - button）
        ALIASES.put("lmb", -100);
        ALIASES.put("leftclick", -100);
        ALIASES.put("mouseleft", -100);
        ALIASES.put("rmb", -99);
        ALIASES.put("rightclick", -99);
        ALIASES.put("mouseright", -99);
        ALIASES.put("mmb", -98);
        ALIASES.put("middleclick", -98);
        ALIASES.put("mousemiddle", -98);
        ALIASES.put("mouse4", -97);
        ALIASES.put("mouse5", -96);
        ALIASES.put("mouse6", -95);
        ALIASES.put("mouse7", -94);
        ALIASES.put("mouse8", -93);
    }

    /**
     * 解析键名。
     *
     * @param input 用户输入，如 "RShift" / "space" / "f5" / "lmb" / "42"
     * @return LWJGL keycode；无法解析返回 {@code null}
     */
    public static Integer parse(String input) {
        if (input == null) return null;
        String s = input.trim();
        if (s.isEmpty()) return null;

        // 先按别名查
        Integer alias = ALIASES.get(s.toLowerCase(Locale.ROOT));
        if (alias != null) return alias;

        // 再尝试直接数字 keycode
        try {
            int code = Integer.parseInt(s);
            return code;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    /**
     * 所有可补全的键名（含 none）。按补全友好度排序：none 最前，
     * 字母/数字开头的常用名其次，纯符号别名垫后 —— 保证空参数按 Tab 时
     * 第一个候选是 none 而不是 "'"。
     */
    public static List<String> names() {
        List<String> out = new ArrayList<>(ALIASES.keySet());
        Collections.sort(out, new java.util.Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                if (a.equals("none")) return -1;
                if (b.equals("none")) return 1;
                boolean an = Character.isLetterOrDigit(a.charAt(0));
                boolean bn = Character.isLetterOrDigit(b.charAt(0));
                if (an != bn) return an ? -1 : 1;
                return a.compareTo(b);
            }
        });
        return out;
    }

    /** 解析失败时给用户的提示（常用键名列表）。 */
    public static String hint() {
        return "§7Keys: §fA §7, §fRShift §7, §fspace §7, §fF5 §7, "
                + "§flmb §7, §frmb §7, §fmouse4 §7, §f42 §7(number), §fnone §7(unbind)";
    }
}