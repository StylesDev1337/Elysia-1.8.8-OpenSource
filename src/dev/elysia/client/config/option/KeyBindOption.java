package dev.elysia.client.config.option;

import dev.elysia.client.config.OneKeyBind;

/**
 * 按键绑定选项（对应原 OneConfig {@code options.impl.KeyBind}）。值为 {@link OneKeyBind}。
 */
public class KeyBindOption extends Option<OneKeyBind> {

    private final String description;
    private final int size;

    public KeyBindOption(String label, String description, int size, OneKeyBind defaultValue) {
        super(label, defaultValue);
        this.description = description == null ? "" : description;
        this.size = size;
    }

    public KeyBindOption(String label, OneKeyBind defaultValue) {
        this(label, "", 1, defaultValue);
    }

    public String getDescription() {
        return description;
    }

    public int getSize() {
        return size;
    }

    @Override
    public void reset() {
        OneKeyBind d = getDefaultValue();
        this.value = d == null ? new OneKeyBind() : d.copy();
    }
}
