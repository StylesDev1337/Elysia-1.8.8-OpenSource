package dev.elysia.client.module.setting;

/**
 * 兼容标记接口：Elysia 旧代码里 {@code Setting<?>} 用于反射扫描（ClickGui / 旧 Module 持久化）。
 * OneConfig 化后 ClickGui 被删除，Module 改用 OneConfig.Config 的扫描机制，
 * 这里保留接口让任何残留的 {@code Setting<?)} 引用仍能编译。
 *
 * <p>真正的控件（Switch / Slider / Dropdown）现在直接继承 OneConfig 的 impl 类，
 * 同时 implements 本接口以保留类型兼容。
 */
public interface Setting<T> {

    T getValue();

    void setValue(T value);
}
