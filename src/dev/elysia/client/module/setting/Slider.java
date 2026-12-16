package dev.elysia.client.module.setting;

import java.util.function.Consumer;

/**
 * 数值滑块 —— 继承 OneConfig 的 Slider 以获得 GUI 渲染，保留 Elysia 的构造器风格、
 * clamp 与 onChange API。getValue() 返回 Number（业务代码一律 .floatValue()/.intValue()）。
 */
public final class Slider extends cc.polyfrost.oneconfig.config.options.impl.Slider implements Setting<Number> {

    public final float min;
    public final float max;
    public final float increment;

    private Consumer<Number> onChange;

    public Slider(String label, float min, float max, float defaultValue) {
        this(label, min, max, 0.1f, "", defaultValue);
    }

    public Slider(String label, float min, float max, float increment, String description, float defaultValue) {
        super(label, min, max, 0, description, false, increment, clamp(defaultValue, min, max));
        this.min = min;
        this.max = max;
        this.increment = increment;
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

    public Slider onChange(Consumer<Number> consumer) {
        this.onChange = consumer;
        return this;
    }

    /** 避免 OneConfig reset() 在构造期触发 Config 序列化把默认值重置掉。 */
    @Override
    public void reset() {
        this.value = getDefaultValue();
    }

    /** 协变返回 Float：Elysia 业务代码直接把 getValue() 当 float 用，保持源码零改动。 */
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
