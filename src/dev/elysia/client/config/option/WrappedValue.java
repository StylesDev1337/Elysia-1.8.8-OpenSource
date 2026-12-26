package dev.elysia.client.config.option;

/**
 * 包装一个任意值并带标签（对应原 OneConfig {@code WrappedValue<V>}）。
 * 目前用于模块的 {@code Enabled} 开关与 HUD 的 {@code HUD Position}。
 */
public class WrappedValue<V> implements ConfigOption {

    private final String label;
    private final Class<?> clz;
    private V value;
    private V defaultValue;

    public WrappedValue(String label, V value) {
        this.clz = value.getClass();
        this.label = label;
        this.defaultValue = value;
        this.value = value;
    }

    public void setDefaultValue(V defaultValue) {
        this.defaultValue = defaultValue;
    }

    public Class<?> getTargetClass() {
        return clz;
    }

    public V getValue() {
        return value;
    }

    public void setValue(V value) {
        this.value = value;
    }

    public String getLabel() {
        return label;
    }

    public V getDefaultValue() {
        return defaultValue;
    }

    @Override
    public void reset() {
        this.value = defaultValue;
    }
}
