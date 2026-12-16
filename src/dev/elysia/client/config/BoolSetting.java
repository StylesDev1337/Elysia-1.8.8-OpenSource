package dev.elysia.client.config;

import dev.elysia.client.config.ConfigManager;

public final class BoolSetting {
    private final String key;
    private final boolean defaultValue;
    private boolean value;

    public BoolSetting(String key, boolean defaultValue) {
        this.key = key;
        this.defaultValue = defaultValue;
        this.value = defaultValue;          // 先给默认，load 后覆盖
    }

    /** 由 ConfigManager.load() 末尾统一调用。 */
    public void load() {
        this.value = ConfigManager.INSTANCE.getBoolean(key, defaultValue);
    }

    public boolean isValue() { return value; }
    public void setValue(boolean v) {
        this.value = v;
        ConfigManager.INSTANCE.set(key, v);
        ConfigManager.INSTANCE.save();     // 立即落盘
    }
    public String getKey() { return key; }
}