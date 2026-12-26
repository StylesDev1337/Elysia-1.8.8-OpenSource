package dev.elysia.client.module.setting;

import dev.elysia.client.config.option.Option;

import java.util.function.Consumer;

/**
 * 布尔开关 —— 自研实现（不再依赖 OneConfig），保留 Index 的构造器风格与 onChange API。
 */
public final class Switch extends Option<Boolean> implements Setting<Boolean> {

    private final String description;
    private final int size;

    private Consumer<Boolean> onChange;

    public Switch(String label, String description, boolean defaultValue) {
        this(label, description, 1, defaultValue);
    }

    public Switch(String label, String description, int size, boolean defaultValue) {
        super(label, defaultValue);
        this.description = description == null ? "" : description;
        this.size = size;
    }

    public Switch(String label, boolean defaultValue) {
        this(label, "", 1, defaultValue);
    }

    public String getDescription() {
        return description;
    }

    public int getSize() {
        return size;
    }

    /** 业务代码用 isEnabled() 读开关。 */
    public boolean isEnabled() {
        return getValue() != null && getValue();
    }

    public Switch onChange(Consumer<Boolean> consumer) {
        this.onChange = consumer;
        return this;
    }

    @Override
    public void setValue(Boolean value) {
        super.setValue(value == null ? Boolean.FALSE : value);
        if (onChange != null) onChange.accept(getValue());
    }
}
