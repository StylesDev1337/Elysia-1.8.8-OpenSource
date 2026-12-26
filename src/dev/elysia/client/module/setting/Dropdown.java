package dev.elysia.client.module.setting;

import dev.elysia.client.config.option.Option;

import java.util.Arrays;
import java.util.function.Consumer;

/**
 * 下拉选择 —— 自研实现。value 存选中索引（Integer），getMode()/getSelected() 返回当前字符串。
 */
public final class Dropdown extends Option<Integer> implements Setting<Integer> {

    private final String[] options;
    private final String description;
    private final int size;

    private Consumer<Integer> onChange;

    public Dropdown(String label, String[] options, int defaultIndex) {
        super(label, clampIndex(defaultIndex, options == null ? 0 : options.length));
        this.options = options == null ? new String[0] : options;
        this.description = "";
        this.size = 1;
    }

    public Dropdown(String label, String value, String... options) {
        super(label, options == null ? 0 : Math.max(0, Arrays.asList(options).indexOf(value)));
        this.options = options == null ? new String[0] : options;
        this.description = "";
        this.size = 1;
    }

    @Override
    public void setValue(Integer value) {
        super.setValue(value == null ? getDefaultValue() : clampIndex(value, options.length));
        if (onChange != null) onChange.accept(getValue());
    }

    public String getMode() {
        if (options.length == 0) return "";
        int idx = getValue() == null ? 0 : getValue();
        return options[clampIndex(idx, options.length)];
    }

    /** Index 兼容别名。 */
    public String getSelected() {
        return getMode();
    }

    public String[] getOptions() {
        return options;
    }

    public String getDescription() {
        return description;
    }

    public int getSize() {
        return size;
    }

    public boolean isMode(String classic) {
        return getMode().equals(classic);
    }

    public Dropdown onChange(Consumer<Integer> consumer) {
        this.onChange = consumer;
        return this;
    }

    private static int clampIndex(int v, int len) {
        if (len <= 0) return 0;
        return Math.max(0, Math.min(len - 1, v));
    }
}
