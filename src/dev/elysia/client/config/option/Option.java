package dev.elysia.client.config.option;

/**
 * 选项基类（对应原 OneConfig {@code Option<V>}）。
 *
 * @param <V> 值类型
 */
public abstract class Option<V> implements ConfigOption {

    private final String label;
    private final V defaultValue;
    public V value;

    public Option(String label, V defaultValue) {
        this.label = label;
        this.defaultValue = defaultValue;
        this.value = defaultValue;
    }

    @Override
    public String getLabel() {
        return label;
    }

    public V getDefaultValue() {
        return defaultValue;
    }

    public V getValue() {
        return value;
    }

    public void setValue(V value) {
        this.value = value;
    }

    @Override
    public void reset() {
        this.value = defaultValue;
    }
}
