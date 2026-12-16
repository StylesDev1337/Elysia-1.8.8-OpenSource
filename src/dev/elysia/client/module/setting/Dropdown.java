package dev.elysia.client.module.setting;

import java.util.function.Consumer;

/**
 * 下拉选择 —— 继承 OneConfig 的 Dropdown 以获得 GUI 渲染，保留 Elysia 的构造器风格、
 * getMode()/getSelected() 与 onChange API。value 存选中索引。
 */
public final class Dropdown extends cc.polyfrost.oneconfig.config.options.impl.Dropdown implements Setting<Integer> {

    private Consumer<Integer> onChange;

    public Dropdown(String label, String[] options, int defaultIndex) {
        super(label, options, "", 1, clampIndex(defaultIndex, options.length));
    }

    public Dropdown(String label, String value, String... options) {
        super(label, value, options);
    }

    /** 避免 OneConfig reset() 在构造期触发 Config 序列化。 */
    @Override
    public void reset() {
        this.value = getDefaultValue();
    }

    /** Elysia 兼容别名。 */
    public String getSelected() {
        return getMode();
    }

    public Dropdown onChange(Consumer<Integer> consumer) {
        this.onChange = consumer;
        return this;
    }

    @Override
    public void setValue(Integer value) {
        super.setValue(value == null ? getDefaultValue() : value);
        if (onChange != null) onChange.accept(getValue());
    }

    private static int clampIndex(int v, int len) {
        if (len <= 0) return 0;
        return Math.max(0, Math.min(len - 1, v));
    }
}
