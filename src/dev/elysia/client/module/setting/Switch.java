package dev.elysia.client.module.setting;

import java.util.function.Consumer;

/**
 * 布尔开关 —— 继承 OneConfig 的 Switch 以获得 GUI 渲染，保留 Elysia 的构造器风格与 onChange API。
 */
public final class Switch extends cc.polyfrost.oneconfig.config.options.impl.Switch implements Setting<Boolean> {

    private Consumer<Boolean> onChange;

    public Switch(String label, String description, boolean defaultValue) {
        super(label, description, defaultValue);
    }

    public Switch(String label, boolean defaultValue) {
        this(label, "", defaultValue);
    }

    /** 避免 OneConfig reset() 在构造期触发 Config 序列化。 */
    @Override
    public void reset() {
        this.value = getDefaultValue();
    }

    /** Elysia 兼容：业务代码用 isEnabled() 读开关。 */
    public boolean isEnabled() {
        return getValue();
    }

    /** Elysia 兼容：值变化回调（OneConfig 的 basicOption listener 之外额外触发）。 */
    public Switch onChange(Consumer<Boolean> consumer) {
        this.onChange = consumer;
        return this;
    }

    @Override
    public void setValue(Boolean value) {
        super.setValue(value);
        if (onChange != null) onChange.accept(value);
    }
}
