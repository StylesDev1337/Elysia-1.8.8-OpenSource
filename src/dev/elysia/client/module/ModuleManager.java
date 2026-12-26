package dev.elysia.client.module;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 模块管理器（单例）。只负责"名字 → 模块"的注册表查询与批量存盘。
 * 配置的加载在 {@link Module#initialize()} 里完成。
 */
public final class ModuleManager {

    public static final ModuleManager INSTANCE = new ModuleManager();

    private ModuleManager() {}

    private final Map<String, Module> modules = new LinkedHashMap<>();

    /** 注册模块（幂等；Module.initialize() 末尾会自动调用）。 */
    public void register(Module module) {
        // 兜底：模块构造器漏掉 initialize() 时，显式登记这一步自动补上，
        // 否则 @Event 方法与开关回调都不会注册，模块看起来"没用"。
        if (!module.isInitialized()) module.initialize();
        String key = module.getName().toLowerCase();
        if (!modules.containsKey(key)) {
            modules.put(key, module);
        }
    }

    public Module get(String name) {
        return name == null ? null : modules.get(name.toLowerCase());
    }

    public <T extends Module> T get(Class<T> type) {
        for (Module m : modules.values()) {
            if (type.isInstance(m)) return type.cast(m);
        }
        return null;
    }

    public Collection<Module> all() {
        return modules.values();
    }

    public List<Module> inCategory(Category category) {
        List<Module> result = new ArrayList<>();
        for (Module m : modules.values()) {
            if (m.getCategory() == category) result.add(m);
        }
        return result;
    }

    /** 逐个模块落盘（关服 / 断线时调用）。 */
    public void save() {
        for (Module m : modules.values()) {
            try {
                m.save();
            } catch (Exception e) {
                System.out.println("[Elysia] failed to save config of " + m.getName() + ": " + e);
            }
        }
    }
}
