package dev.elysia.client.module.setting;

import dev.elysia.client.config.option.Option;

import java.util.function.Consumer;

/**
 * 数值滑块 —— 自研实现，保留 Index 的构造器风格、clamp 与 onChange API。
 * getValue() 协变返回 Float（业务代码直接当 float 用）。
 */
public final class Slider extends Option<Number> implements Setting<Number> {

    public final float min;
    public final float max;
    public final float increment;
    private final String description;

    private Consumer<Number> onChange;

    public Slider(String label, float min, float max, float defaultValue) {
        this(label, min, max, 0.1f, "", defaultValue);
    }

    public Slider(String label, float min, float max, float increment, String description, float defaultValue) {
        super(label, clamp(defaultValue, min, max));
        this.min = min;
        this.max = max;
        this.increment = increment;
        this.description = description == null ? "" : description;
    }

    public Slider(String label, float defaultValue, float min, float max, float increment, String description) {
        this(label, min, max, increment, description, defaultValue);
    }

    public Slider(String label, Number value, Number minimum, Number maximum) {
        this(label, minimum.floatValue(), maximum.floatValue(), value.floatValue());
    }

    public Slider(String label, float defaultValue, float min, float max, float increment) {
        this(label, min, max, increment, "", defaultValue);
    }

    public float getMin() {
        return min;
    }

    public float getMax() {
        return max;
    }

    public float getIncrement() {
        return increment;
    }

    public String getDescription() {
        return description;
    }

    public Slider onChange(Consumer<Number> consumer) {
        this.onChange = consumer;
        return this;
    }

    @Override
    public Float getValue() {
        Number v = super.getValue();
        return v == null ? 0f : v.floatValue();
    }

    @Override
    public void setValue(Number value) {
        super.setValue(value == null ? getDefaultValue() : clamp(value.floatValue(), min, max));
        if (onChange != null) onChange.accept(getValue());
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }
}
