package dev.elysia.client.config.option;

/**
 * 所有可被配置序列化 / ClickGui 渲染的选项的统一标记接口。
 */
public interface ConfigOption {

    String getLabel();

    /** 恢复默认值。 */
    void reset();
}
