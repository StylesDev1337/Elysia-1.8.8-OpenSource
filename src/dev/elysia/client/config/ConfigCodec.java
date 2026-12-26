package dev.elysia.client.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.elysia.client.config.option.ColorOption;
import dev.elysia.client.config.option.ConfigOption;
import dev.elysia.client.config.option.HudOption;
import dev.elysia.client.config.option.KeyBindOption;
import dev.elysia.client.config.option.WrappedValue;
import dev.elysia.client.gui.hud.Position;
import dev.elysia.client.module.setting.Dropdown;
import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.module.setting.Switch;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;

/**
 * Elysia 自研配置序列化器（替代 OneConfig 的 {@code Config.saveConfig / parseConfig}）。
 *
 * <p>JSON 格式与 OneConfig 版本逐字段保持一致，旧的 modules.json / hud.json 可直接读取：
 * <ul>
 *   <li>Switch → boolean；Slider → number；Dropdown → 整数索引；</li>
 *   <li>ColorOption → {@code {"hsba":[h,s,b,a],"dataBit":-1}}；</li>
 *   <li>KeyBindOption → {@code {"keyBinds":[...]}}；</li>
 *   <li>WrappedValue&lt;Boolean&gt; → boolean（模块的 Enabled）；</li>
 *   <li>WrappedValue&lt;Position&gt; → {@code {"anchor":"0".."8","x":..,"y":..}}；</li>
 *   <li>HudOption / {@link dev.elysia.client.gui.hud.Hud} → 递归保存全部 WrappedValue / Switch / Slider 字段。</li>
 * </ul>
 */
public final class ConfigCodec {

    private ConfigCodec() {}

    /** 类自身字段在前、父类字段在后（与旧 getAllFields 顺序一致）。 */
    public static ArrayList<Field> getAllFields(Class<?> clazz) {
        ArrayList<Field> fields = new ArrayList<Field>();
        for (Class<?> c = clazz; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (!field.isSynthetic()) {
                    fields.add(field);
                }
            }
        }
        return fields;
    }

    // ============================================================
    //  保存
    // ============================================================

    public static JsonObject save(Object target) {
        JsonObject out = new JsonObject();
        try {
            saveInto(out, target);
        } catch (Exception e) {
            System.out.println("[Elysia] failed to serialize config: " + e);
        }
        return out;
    }

    private static void saveInto(JsonObject out, Object target) {
        if (target == null) return;
        for (Field field : getAllFields(target.getClass())) {
            if (Modifier.isStatic(field.getModifiers()) || Modifier.isTransient(field.getModifiers())) continue;
            Object obj;
            try {
                field.setAccessible(true);
                obj = field.get(target);
            } catch (Exception e) {
                continue;
            }
            if (obj == null) continue;
            try {
                if (obj instanceof WrappedValue<?>) {
                    saveWrapped(out, (WrappedValue<?>) obj);
                } else if (obj instanceof ConfigOption) {
                    saveOption(out, (ConfigOption) obj);
                }
            } catch (Exception e) {
                System.out.println("[Elysia] failed to save option '" + field.getName() + "': " + e);
            }
        }
    }

    private static void saveOption(JsonObject out, ConfigOption option) {
        String label = option.getLabel();
        if (option instanceof HudOption) {
            HudOption ho = (HudOption) option;
            if (ho.getValue() != null) out.add(label, save(ho.getValue()));
        } else if (option instanceof ColorOption) {
            OneColor oc = ((ColorOption) option).getValue();
            if (oc == null) return;
            JsonObject o = new JsonObject();
            JsonArray hsba = new JsonArray();
            for (short s : oc.hsba) hsba.add(new JsonPrimitive(s));
            o.add("hsba", hsba);
            o.addProperty("dataBit", oc.dataBit);
            out.add(label, o);
        } else if (option instanceof KeyBindOption) {
            KeyBindOption ko = (KeyBindOption) option;
            if (ko.getValue() == null) return;
            JsonObject o = new JsonObject();
            JsonArray arr = new JsonArray();
            for (Integer key : ko.getValue().keyBinds) arr.add(new JsonPrimitive(key));
            o.add("keyBinds", arr);
            out.add(label, o);
        } else if (option instanceof Switch) {
            Switch sw = (Switch) option;
            out.addProperty(label, sw.getValue() != null && sw.getValue());
        } else if (option instanceof Slider) {
            Number v = ((Slider) option).getValue();
            if (v != null) out.addProperty(label, v);
        } else if (option instanceof Dropdown) {
            Integer v = ((Dropdown) option).getValue();
            out.addProperty(label, v == null ? 0 : v);
        }
    }

    @SuppressWarnings("unchecked")
    private static void saveWrapped(JsonObject out, WrappedValue<?> wv) {
        String label = wv.getLabel();
        Class<?> clz = wv.getTargetClass();
        Object value = wv.getValue();
        if (value == null) return;
        if (clz.isAssignableFrom(Boolean.class)) {
            out.addProperty(label, (Boolean) value);
        } else if (clz.isAssignableFrom(Character.class)) {
            out.addProperty(label, (Character) value);
        } else if (clz.isAssignableFrom(Short.class)) {
            out.addProperty(label, (Short) value);
        } else if (clz.isAssignableFrom(Byte.class)) {
            out.addProperty(label, (Byte) value);
        } else if (clz.isAssignableFrom(Integer.class)) {
            out.addProperty(label, (Integer) value);
        } else if (clz.isAssignableFrom(Float.class)) {
            out.addProperty(label, (Float) value);
        } else if (clz.isAssignableFrom(Double.class)) {
            out.addProperty(label, (Double) value);
        } else if (clz.isAssignableFrom(Long.class)) {
            out.addProperty(label, (Long) value);
        } else if (clz.isAssignableFrom(String.class)) {
            out.addProperty(label, (String) value);
        } else if (clz.isAssignableFrom(Position.class)) {
            out.add(label, savePosition((Position) value));
        }
    }

    private static JsonObject savePosition(Position position) {
        JsonObject po = new JsonObject();
        if (position.anchor == null) position.anchor = Position.AnchorPosition.TOP_LEFT;
        po.addProperty("anchor", String.valueOf(position.anchor.ordinal()));
        po.addProperty("x", position.x);
        po.addProperty("y", position.y);
        return po;
    }

    // ============================================================
    //  读取
    // ============================================================

    public static void load(JsonObject in, Object target) {
        if (in == null || target == null) return;
        try {
            loadInto(in, target);
        } catch (Exception e) {
            System.out.println("[Elysia] failed to parse config: " + e);
        }
    }

    private static void loadInto(JsonObject in, Object target) {
        for (Field field : getAllFields(target.getClass())) {
            if (Modifier.isStatic(field.getModifiers()) || Modifier.isTransient(field.getModifiers())) continue;
            Object obj;
            try {
                field.setAccessible(true);
                obj = field.get(target);
            } catch (Exception e) {
                continue;
            }
            if (obj == null) continue;
            try {
                if (obj instanceof WrappedValue<?>) {
                    loadWrapped(in, (WrappedValue<?>) obj);
                } else if (obj instanceof ConfigOption) {
                    loadOption(in, (ConfigOption) obj);
                }
            } catch (Exception e) {
                System.out.println("[Elysia] failed to load option '" + field.getName() + "': " + e);
            }
        }
    }

    private static void loadOption(JsonObject in, ConfigOption option) {
        if (!(option instanceof dev.elysia.client.config.option.Option<?>)) return;
        dev.elysia.client.config.option.Option<?> opt = (dev.elysia.client.config.option.Option<?>) option;
        String label = opt.getLabel();
        JsonElement el = in.get(label);
        if (el == null || el.isJsonNull()) return;

        if (opt instanceof HudOption) {
            if (el.isJsonObject()) loadInto(el.getAsJsonObject(), ((HudOption) opt).getValue());
        } else if (opt instanceof ColorOption) {
            if (!el.isJsonObject()) return;
            JsonObject o = el.getAsJsonObject();
            JsonArray hsba = o.getAsJsonArray("hsba");
            if (hsba == null || hsba.size() < 4) return;
            int dataBit = o.has("dataBit") ? o.get("dataBit").getAsInt() : -1;
            OneColor c = new OneColor(
                    hsba.get(0).getAsNumber().intValue(),
                    hsba.get(1).getAsNumber().intValue(),
                    hsba.get(2).getAsNumber().intValue(),
                    hsba.get(3).getAsNumber().intValue(),
                    dataBit);
            ((ColorOption) opt).setValue(c);
        } else if (opt instanceof KeyBindOption) {
            if (!el.isJsonObject()) return;
            JsonObject o = el.getAsJsonObject();
            OneKeyBind kb = new OneKeyBind();
            if (o.has("keyBinds")) {
                JsonArray arr = o.getAsJsonArray("keyBinds");
                for (int i = 0; i < arr.size(); i++) kb.keyBinds.add(arr.get(i).getAsNumber().intValue());
            }
            ((KeyBindOption) opt).setValue(kb);
        } else if (opt instanceof Switch) {
            if (el.isJsonPrimitive()) ((Switch) opt).setValue(el.getAsBoolean());
        } else if (opt instanceof Slider) {
            if (el.isJsonPrimitive()) ((Slider) opt).setValue(el.getAsNumber());
        } else if (opt instanceof Dropdown) {
            if (el.isJsonPrimitive()) ((Dropdown) opt).setValue(el.getAsNumber().intValue());
        }
    }

    @SuppressWarnings("unchecked")
    private static void loadWrapped(JsonObject in, WrappedValue<?> wv) {
        String label = wv.getLabel();
        JsonElement el = in.get(label);
        if (el == null || el.isJsonNull()) return;
        Class<?> clz = wv.getTargetClass();
        if (clz.isAssignableFrom(Boolean.class)) {
            ((WrappedValue<Boolean>) wv).setValue(el.getAsBoolean());
        } else if (clz.isAssignableFrom(Character.class)) {
            ((WrappedValue<Character>) wv).setValue(el.getAsCharacter());
        } else if (clz.isAssignableFrom(Short.class)) {
            ((WrappedValue<Short>) wv).setValue(el.getAsShort());
        } else if (clz.isAssignableFrom(Byte.class)) {
            ((WrappedValue<Byte>) wv).setValue(el.getAsByte());
        } else if (clz.isAssignableFrom(Integer.class)) {
            ((WrappedValue<Integer>) wv).setValue(el.getAsInt());
        } else if (clz.isAssignableFrom(Float.class)) {
            ((WrappedValue<Float>) wv).setValue(el.getAsFloat());
        } else if (clz.isAssignableFrom(Double.class)) {
            ((WrappedValue<Double>) wv).setValue(el.getAsDouble());
        } else if (clz.isAssignableFrom(Long.class)) {
            ((WrappedValue<Long>) wv).setValue(el.getAsLong());
        } else if (clz.isAssignableFrom(String.class)) {
            ((WrappedValue<String>) wv).setValue(el.getAsString());
        } else if (clz.isAssignableFrom(Position.class)) {
            loadPosition(el, (WrappedValue<Position>) wv);
        }
    }

    private static void loadPosition(JsonElement el, WrappedValue<Position> casted) {
        if (!el.isJsonObject()) return;
        JsonObject po = el.getAsJsonObject();
        Position old = casted.getValue();
        if (old == null) return;
        if (old.anchor == null) old.anchor = Position.AnchorPosition.TOP_LEFT;
        if (po.has("anchor")) {
            try {
                int anchor = Integer.parseInt(po.get("anchor").getAsString());
                Position.AnchorPosition[] anchors = Position.AnchorPosition.values();
                old.anchor = anchors[Math.max(0, Math.min(anchors.length - 1, anchor))];
            } catch (Exception ignored) {
            }
        }
        if (po.has("x")) old.x = po.get("x").getAsFloat();
        if (po.has("y")) old.y = po.get("y").getAsFloat();
        casted.setValue(old);
    }
}
