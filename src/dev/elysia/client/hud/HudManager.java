package dev.elysia.client.hud;

import dev.elysia.client.config.option.HudOption;
import dev.elysia.client.event.Event;
import dev.elysia.client.event.EventManager;
import dev.elysia.client.event.Priority;
import dev.elysia.client.event.events.NewRender2DEvent;
import dev.elysia.client.event.events.Render2DEvent;
import dev.elysia.client.module.Module;
import dev.elysia.client.module.ModuleManager;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

/**
 * 自研 HUD 渲染管理器（替代 OneConfig 的 HudCore）。
 *
 * <p>自动扫描所有模块里的 {@link HudOption} 字段，在 {@code NewRender2DEvent}
 * 中逐个调用 {@link Hud#drawAll(boolean)}；不再依赖 OneConfig 的 Config.initialize。
 */
public final class HudManager {

    public static final HudManager INSTANCE = new HudManager();

    /** 是否处于 HUD 编辑模式（示例渲染）。 */
    public static boolean editing = false;

    private final List<HudOption> options = new ArrayList<HudOption>();
    private boolean scanned = false;

    private HudManager() {}

    public void rescan() {
        options.clear();
        for (Module module : ModuleManager.INSTANCE.all()) {
            for (Field field : dev.elysia.client.config.ConfigCodec.getAllFields(module.getClass())) {
                if (Modifier.isStatic(field.getModifiers()) || Modifier.isTransient(field.getModifiers())) continue;
                if (!HudOption.class.isAssignableFrom(field.getType())) continue;
                try {
                    field.setAccessible(true);
                    Object value = field.get(module);
                    if (value instanceof HudOption) options.add((HudOption) value);
                } catch (Exception ignored) {
                }
            }
        }
        scanned = true;
    }

    @Event(Priority.LOW)
    public void onRender(NewRender2DEvent e) {
        if (!scanned) rescan();
        for (int i = 0; i < options.size(); i++) {
            Hud hud = options.get(i).getValue();
            if (hud == null || !hud.isEnabled()) continue;
            hud.deltaTicks = e.getPartialTicks();
            hud.drawAll(editing);
        }
    }

    /** 供编辑模式使用：返回所有 HUD 选项。 */
    public List<HudOption> allOptions() {
        if (!scanned) rescan();
        return options;
    }

    public static void register() {
        EventManager.INSTANCE.register(INSTANCE);
    }
}
