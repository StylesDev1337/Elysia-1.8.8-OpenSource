package dev.elysia.client.gui.clickgui;

import dev.elysia.client.nvg.font.Fonts;
import dev.elysia.client.config.ConfigCodec;
import dev.elysia.client.config.OneColor;
import dev.elysia.client.config.OneKeyBind;
import dev.elysia.client.config.option.ColorOption;
import dev.elysia.client.config.option.ConfigOption;
import dev.elysia.client.config.option.KeyBindOption;
import dev.elysia.client.gui.clickgui.anim.CustomAnimation;
import dev.elysia.client.module.impl.render.HUD;
import dev.elysia.client.module.setting.Dropdown;
import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.module.setting.Switch;
import dev.elysia.client.nvg.render.RenderUtil;
import org.lwjgl.input.Keyboard;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * ClickGui 单个模块按钮 + 自研选项控件（Switch / Slider / Dropdown / Color / KeyBind）。
 *
 * <p>视觉统一 10% 黑底 + 动态主题色（{@link HUD#accentColor()}），
 * 左键切模块、右键展开设置，设置修改立即落盘。
 */
public class ModuleButton extends Movable {

    public static final float HEIGHT = 20f;

    private static final float PAD_X = 7f;
    private static final float ROW_SWITCH = 18f;
    private static final float ROW_SLIDER = 25f;
    private static final float ROW_DROPDOWN = 18f;
    private static final float ROW_COLOR = 18f;
    private static final float ROW_KEYBIND = 18f;
    private static final float LIST_ROW = 12f;
    private static final float COLOR_ROW = 13f;

    private final dev.elysia.client.module.Module module;
    private final List<ConfigOption> options = new ArrayList<ConfigOption>();

    private final CustomAnimation extendAnimation = new CustomAnimation(220, 0, 0);
    private boolean extended;
    private int openDropdown = -1;
    private int openColor = -1;
    private int draggingSlider = -1;
    private int draggingColor = -1;
    private int draggingChannel = -1;
    private boolean listeningBind = false;

    public ModuleButton(dev.elysia.client.module.Module module) {
        this.module = module;
        collectOptions();
    }

    private void collectOptions() {
        try {
            for (Field field : ConfigCodec.getAllFields(module.getClass())) {
                if (Modifier.isStatic(field.getModifiers()) || Modifier.isTransient(field.getModifiers())) continue;
                field.setAccessible(true);
                Object value = field.get(module);
                if (value instanceof Switch || value instanceof Slider
                        || value instanceof Dropdown || value instanceof ColorOption
                        || value instanceof KeyBindOption) {
                    options.add((ConfigOption) value);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    public dev.elysia.client.module.Module getModule() { return module; }
    public boolean isExtended() { return extended; }
    public boolean isListeningBind() { return listeningBind; }

    public void cancelBindListen() { listeningBind = false; }

    /** 键盘输入：等待绑定按键时捕获。 */
    public boolean keyTyped(int keyCode) {
        if (!listeningBind) return false;
        listeningBind = false;
        for (ConfigOption opt : options) {
            if (opt instanceof KeyBindOption) {
                OneKeyBind kb = ((KeyBindOption) opt).getValue();
                if (kb == null) {
                    kb = new OneKeyBind();
                    ((KeyBindOption) opt).setValue(kb);
                }
                kb.clearKeys();
                if (keyCode != Keyboard.KEY_ESCAPE && keyCode > 0) kb.addKey(keyCode);
                module.save();
                break;
            }
        }
        return true;
    }

    public float getTotalHeight() {
        return HEIGHT + (float) extendAnimation.getOutput();
    }

    // ============================================================
    //  更新 / 渲染
    // ============================================================

    @Override
    public void update(float x, float y, float width, float height, int mouseX, int mouseY) {
        super.update(x, y, width, HEIGHT, mouseX, mouseY);
        extendAnimation.setEndPoint(extended ? contentHeight() : 0);
    }

    public void render() {
        int accent = HUD.accentColor();
        boolean on = module.isEnabled();

        int bg = on ? RenderUtil.withAlpha(accent, hovering ? 0.28f : 0.20f)
                : (hovering ? HUD.tint(0x1E) : HUD.tint(0x0E));
        RenderUtil.drawRoundedRect(x, y, width, HEIGHT, 6f, bg);
        if (on) {
            RenderUtil.drawRoundedRect(x, y + 3f, 2.5f, HEIGHT - 6f, 1.25f, accent);
        }

        int textColor = 0xFFF2F2F2;
        RenderUtil.drawStringVCentered(module.getName(), x + 9f, y + HEIGHT / 2f,
                textColor, 11f, Fonts.SPACE_GROTESK_MEDIUM);

        if (!options.isEmpty()) {
            float ax = x + width - 10f;
            float ay = y + HEIGHT / 2f;
            int arrow = on || hovering ? accent : 0x80FFFFFF;
            if (extended) {
                RenderUtil.drawTriangle(ax - 2.5f, ay + 1.5f, ax + 2.5f, ay + 1.5f, ax, ay - 1.5f, arrow);
            } else {
                RenderUtil.drawTriangle(ax - 2.5f, ay - 1.5f, ax + 2.5f, ay - 1.5f, ax, ay + 1.5f, arrow);
            }
        }

        if (extended && !options.isEmpty() && extendAnimation.getOutput() > 0.5f) {
            renderSettings(accent);
        }
    }

    private float sx() { return x + PAD_X; }
    private float sw() { return width - PAD_X * 2f; }
    private float firstSettingY() { return y + HEIGHT + 2f; }

    private float optionHeight(int index) {
        ConfigOption opt = options.get(index);
        if (opt instanceof Switch) return ROW_SWITCH;
        if (opt instanceof Slider) return ROW_SLIDER;
        if (opt instanceof Dropdown) {
            return ROW_DROPDOWN + (openDropdown == index
                    ? ((Dropdown) opt).getOptions().length * LIST_ROW + 2f : 0f);
        }
        if (opt instanceof ColorOption) {
            return ROW_COLOR + (openColor == index ? 4f * COLOR_ROW + 2f : 0f);
        }
        if (opt instanceof KeyBindOption) return ROW_KEYBIND;
        return 16f;
    }

    private float contentHeight() {
        if (options.isEmpty()) return 0f;
        float h = 6f;
        for (int i = 0; i < options.size(); i++) h += optionHeight(i);
        return h + 5f;
    }

    private void renderSettings(int accent) {
        float sx = sx();
        float sw = sw();
        float sy = firstSettingY();
        for (int i = 0; i < options.size(); i++) {
            ConfigOption opt = options.get(i);
            float oh = optionHeight(i);
            if (opt instanceof Switch) renderSwitch((Switch) opt, sx, sy, sw, accent);
            else if (opt instanceof Slider) renderSlider((Slider) opt, sx, sy, sw, accent);
            else if (opt instanceof Dropdown) renderDropdown(i, (Dropdown) opt, sx, sy, sw, accent);
            else if (opt instanceof ColorOption) renderColor(i, (ColorOption) opt, sx, sy, sw, accent);
            else if (opt instanceof KeyBindOption) renderKeyBind((KeyBindOption) opt, sx, sy, sw, accent);
            sy += oh;
        }
    }

    private static void label(String text, float x, float cy, int accent) {
        RenderUtil.drawStringVCentered(text, x, cy, 0xFFD8D8D8, 10f, Fonts.SPACE_GROTESK_MEDIUM);
    }

    private void renderSwitch(Switch opt, float sx, float sy, float sw, int accent) {
        float cy = sy + ROW_SWITCH / 2f;
        label(opt.getLabel(), sx, cy, accent);
        float trackW = 20f, trackH = 10f;
        float tx = sx + sw - trackW;
        float ty = cy - trackH / 2f;
        boolean on = opt.isEnabled();
        RenderUtil.drawRoundedRect(tx, ty, trackW, trackH, trackH / 2f,
                on ? accent : HUD.tint(0x2E));
        float kx = on ? tx + trackW - trackH / 2f : tx + trackH / 2f;
        RenderUtil.drawCircle(kx, cy, trackH / 2f - 1.3f, 0xFFFFFFFF);
    }

    private void renderSlider(Slider opt, float sx, float sy, float sw, int accent) {
        float value = opt.getValue();
        String text = formatValue(value, opt.increment);
        label(opt.getLabel(), sx, sy + 7f, accent);
        float tw = RenderUtil.getStringWidth(text, 10f, Fonts.SPACE_GROTESK_MEDIUM);
        RenderUtil.drawStringVCentered(text, sx + sw - tw, sy + 7f,
                0xFFA8A8A8, 10f, Fonts.SPACE_GROTESK_MEDIUM);

        float range = opt.max - opt.min;
        float t = range <= 0f ? 0f : (value - opt.min) / range;
        t = Math.max(0f, Math.min(1f, t));
        float by = sy + 17f, bh = 4f;
        RenderUtil.drawRoundedRect(sx, by, sw, bh, bh / 2f, HUD.tint(0x22));
        float fw = sw * t;
        if (fw > 0.5f) RenderUtil.drawRoundedRect(sx, by, fw, bh, bh / 2f, accent);
        RenderUtil.drawCircle(sx + fw, by + bh / 2f, 3.6f, 0xE6101010);
        RenderUtil.drawCircle(sx + fw, by + bh / 2f, 2.4f, 0xFFFFFFFF);
    }

    private void renderDropdown(int index, Dropdown opt, float sx, float sy, float sw, int accent) {
        boolean open = openDropdown == index;
        RenderUtil.drawRoundedRect(sx, sy, sw, 14f, 4f, HUD.tint(0x14));
        label(opt.getLabel(), sx + 5f, sy + 7f, accent);
        String mode = opt.getMode();
        float mw = RenderUtil.getStringWidth(mode, 10f, Fonts.SPACE_GROTESK_MEDIUM);
        RenderUtil.drawStringVCentered(mode, sx + sw - 13f - mw, sy + 7f,
                accent, 10f, Fonts.SPACE_GROTESK_MEDIUM);

        float ax = sx + sw - 8f, ay = sy + 7f;
        int arrow = open ? accent : 0x90FFFFFF;
        if (open) RenderUtil.drawTriangle(ax - 2.5f, ay + 1.5f, ax + 2.5f, ay + 1.5f, ax, ay - 1.5f, arrow);
        else RenderUtil.drawTriangle(ax - 2.5f, ay - 1.5f, ax + 2.5f, ay - 1.5f, ax, ay + 1.5f, arrow);

        if (open) {
            String[] opts = opt.getOptions();
            float ly = sy + ROW_DROPDOWN;
            RenderUtil.drawRoundedRect(sx, ly, sw, opts.length * LIST_ROW + 2f, 4f, 0x12000000);
            int selected = opt.getValue() == null ? 0 : opt.getValue();
            for (int k = 0; k < opts.length; k++) {
                float ry = ly + 1f + k * LIST_ROW;
                if (hovering(mouseX, mouseY, sx, ry, sw, LIST_ROW)) {
                    RenderUtil.drawRoundedRect(sx + 1f, ry, sw - 2f, LIST_ROW, 3f, HUD.tint(0x1A));
                }
                int col = k == selected ? accent : 0xFFD0D0D0;
                RenderUtil.drawStringVCentered(opts[k], sx + 5f, ry + LIST_ROW / 2f,
                        col, 10f, Fonts.SPACE_GROTESK_MEDIUM);
            }
        }
    }

    private void renderColor(int index, ColorOption opt, float sx, float sy, float sw, int accent) {
        boolean open = openColor == index;
        label(opt.getLabel(), sx, sy + ROW_COLOR / 2f, accent);
        OneColor oc = opt.getValue();
        int rgb = oc == null ? 0xFFFFFFFF : oc.getRGB();
        float cw = 24f, ch = 12f;
        float cx = sx + sw - cw;
        float cy = sy + ROW_COLOR / 2f - ch / 2f;
        RenderUtil.drawRoundedRect(cx, cy, cw, ch, 3f, 0xFFFFFFFF);
        RenderUtil.drawRoundedRect(cx, cy, cw, ch, 3f, rgb | 0xFF000000);
        RenderUtil.drawRoundedOutline(cx, cy, cw, ch, 3f, 1f, 0, 0x33FFFFFF);

        if (open && oc != null) {
            float ly = sy + ROW_COLOR;
            String[] labels = {"H", "S", "B", "A"};
            int[] maxs = {360, 100, 100, 255};
            float bx = sx + 12f;
            float bw = sw - 12f;
            for (int c = 0; c < 4; c++) {
                float ry = ly + c * COLOR_ROW;
                float midY = ry + COLOR_ROW / 2f;
                RenderUtil.drawStringVCentered(labels[c], sx, midY,
                        0xFFB8B8B8, 9f, Fonts.SPACE_GROTESK_MEDIUM);
                float t = Math.max(0f, Math.min(1f, oc.hsba[c] / (float) maxs[c]));
                float by = midY - 3f;
                if (c == 0) {
                    RenderUtil.drawHSBBox(bx, by, bw, 6f, 0);
                } else {
                    OneColor tmp = oc.copy();
                    tmp.setHSBA(c, maxs[c]);
                    RenderUtil.drawRoundedRect(bx, by, bw, 6f, 3f, tmp.getRGB());
                }
                RenderUtil.drawCircle(bx + bw * t, midY, 4f, 0xFF161616);
                RenderUtil.drawCircle(bx + bw * t, midY, 3f, 0xFFFFFFFF);
            }
        }
    }

    private void renderKeyBind(KeyBindOption opt, float sx, float sy, float sw, int accent) {
        float cy = sy + ROW_KEYBIND / 2f;
        label(opt.getLabel(), sx, cy, accent);
        String text;
        if (listeningBind) {
            text = "Listening...";
        } else {
            OneKeyBind kb = opt.getValue();
            text = kb == null || kb.getKeyBinds().isEmpty()
                    ? "None" : Keyboard.getKeyName(kb.getKeyBinds().get(0));
        }
        float bw = Math.max(40f, RenderUtil.getStringWidth(text, 10f, Fonts.SPACE_GROTESK_MEDIUM) + 14f);
        float bx = sx + sw - bw;
        RenderUtil.drawRoundedRect(bx, cy - 7f, bw, 14f, 4f,
                listeningBind ? RenderUtil.withAlpha(accent, 0.3f) : HUD.tint(0x14));
        RenderUtil.drawStringVCentered(text, bx + 7f, cy,
                listeningBind || text.equals("None") ? accent : 0xFFE0E0E0,
                10f, Fonts.SPACE_GROTESK_MEDIUM);
    }

    private static String formatValue(float value, float increment) {
        int decimals;
        if (increment >= 1f) decimals = 0;
        else if (increment >= 0.1f) decimals = 1;
        else if (increment >= 0.01f) decimals = 2;
        else decimals = 3;
        return String.format(Locale.ROOT, "%." + decimals + "f", value);
    }

    // ============================================================
    //  输入
    // ============================================================

    @Override
    public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        draggingSlider = -1;
        draggingColor = -1;
        draggingChannel = -1;

        if (hovering(mouseX, mouseY, x, y, width, HEIGHT)) {
            if (mouseButton == 0) {
                module.toggle();
            } else if (mouseButton == 1 && !options.isEmpty()) {
                extended = !extended;
                if (!extended) {
                    openDropdown = -1;
                    openColor = -1;
                    listeningBind = false;
                }
            }
            return;
        }

        if (!extended || options.isEmpty() || extendAnimation.getOutput() <= 0.5f) return;
        if (mouseX < x || mouseX > x + width) return;

        float sx = sx();
        float sw = sw();
        float sy = firstSettingY();
        for (int i = 0; i < options.size(); i++) {
            ConfigOption opt = options.get(i);
            float oh = optionHeight(i);
            if (mouseY >= sy && mouseY <= sy + oh) {
                handleSettingClick(i, opt, sx, sy, sw, mouseX, mouseY, mouseButton);
                return;
            }
            sy += oh;
        }
    }

    private void handleSettingClick(int index, ConfigOption opt, float sx, float sy, float sw,
                                    int mouseX, int mouseY, int mouseButton) {
        if (opt instanceof Switch) {
            if (mouseButton == 0) {
                Switch s = (Switch) opt;
                s.setValue(!s.isEnabled());
                module.save();
            }
        } else if (opt instanceof Slider) {
            if (mouseButton == 0 && mouseY >= sy + 12f) {
                draggingSlider = index;
                updateSliderFromMouse(index, mouseX);
            }
        } else if (opt instanceof Dropdown) {
            Dropdown dd = (Dropdown) opt;
            if (openDropdown == index) {
                if (mouseY < sy + ROW_DROPDOWN) {
                    openDropdown = -1;
                    return;
                }
                int k = (int) ((mouseY - (sy + ROW_DROPDOWN + 1f)) / LIST_ROW);
                if (k >= 0 && k < dd.getOptions().length) {
                    dd.setValue(k);
                    openDropdown = -1;
                    module.save();
                }
            } else if (mouseButton == 0) {
                openDropdown = index;
                openColor = -1;
                listeningBind = false;
            }
        } else if (opt instanceof ColorOption) {
            if (openColor == index) {
                if (mouseY <= sy + ROW_COLOR) {
                    openColor = -1;
                    return;
                }
                int ch = (int) ((mouseY - (sy + ROW_COLOR)) / COLOR_ROW);
                ch = Math.max(0, Math.min(3, ch));
                if (mouseButton == 0) {
                    draggingColor = index;
                    draggingChannel = ch;
                    updateColorFromMouse(index, ch, mouseX);
                }
            } else if (mouseButton == 0) {
                openColor = index;
                openDropdown = -1;
                listeningBind = false;
            }
        } else if (opt instanceof KeyBindOption) {
            if (mouseButton == 0) {
                listeningBind = !listeningBind;
                openDropdown = -1;
                openColor = -1;
            }
        }
    }

    @Override
    public void mouseClickMove(int mouseX, int mouseY, int clickedMouseButton) {
        if (draggingSlider >= 0) updateSliderFromMouse(draggingSlider, mouseX);
        if (draggingColor >= 0) updateColorFromMouse(draggingColor, draggingChannel, mouseX);
    }

    @Override
    public void mouseReleased(int mouseX, int mouseY, int state) {
        if (draggingSlider >= 0 || draggingColor >= 0) module.save();
        draggingSlider = -1;
        draggingColor = -1;
        draggingChannel = -1;
    }

    private void updateSliderFromMouse(int index, int mouseX) {
        if (index < 0 || index >= options.size()) return;
        ConfigOption opt = options.get(index);
        if (!(opt instanceof Slider)) return;
        Slider s = (Slider) opt;
        float sx = sx();
        float sw = sw();
        float t = Math.max(0f, Math.min(1f, (mouseX - sx) / sw));
        float raw = s.min + (s.max - s.min) * t;
        float inc = s.increment > 0f ? s.increment : 0.01f;
        float snapped = (float) (Math.round(raw / inc) * (double) inc);
        snapped = Math.round(snapped * 10000f) / 10000f;
        s.setValue(Math.max(s.min, Math.min(s.max, snapped)));
    }

    private void updateColorFromMouse(int index, int channel, int mouseX) {
        if (index < 0 || index >= options.size()) return;
        ConfigOption opt = options.get(index);
        if (!(opt instanceof ColorOption)) return;
        OneColor oc = ((ColorOption) opt).getValue();
        if (oc == null || channel < 0 || channel > 3) return;
        float bx = sx() + 12f;
        float bw = sw() - 12f;
        if (bw <= 0f) return;
        float t = Math.max(0f, Math.min(1f, (mouseX - bx) / bw));
        int[] maxs = {360, 100, 100, 255};
        oc.setHSBA(channel, Math.round(t * maxs[channel]));
    }
}
