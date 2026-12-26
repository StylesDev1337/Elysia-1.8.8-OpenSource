package dev.elysia.client.module.setting;

/**
 * 兼容标记接口：所有模块设置项（Switch / Slider / Dropdown / 颜色 / HUD 等）的公共类型。
 */
public interface Setting<T> {

    T getValue();

    void setValue(T value);
}
