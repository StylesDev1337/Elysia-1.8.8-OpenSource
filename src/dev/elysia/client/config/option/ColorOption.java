package dev.elysia.client.config.option;

import dev.elysia.client.config.OneColor;

/**
 * 颜色选项（对应原 OneConfig {@code options.impl.Color}）。值为 {@link OneColor}。
 */
public class ColorOption extends Option<OneColor> {

    private final String description;
    private final boolean allowAlpha;
    private final int size;

    public ColorOption(String label, String description, boolean allowAlpha, int size, OneColor defaultValue) {
        super(label, defaultValue);
        this.description = description == null ? "" : description;
        this.allowAlpha = allowAlpha;
        this.size = size;
    }

    public ColorOption(String label, String description, boolean allowAlpha, OneColor defaultValue) {
        this(label, description, allowAlpha, 1, defaultValue);
    }

    public ColorOption(String label, String description, OneColor defaultValue) {
        this(label, description, true, 1, defaultValue);
    }

    public ColorOption(String label, boolean allowAlpha, OneColor defaultValue) {
        this(label, "", allowAlpha, 1, defaultValue);
    }

    public ColorOption(String label, OneColor defaultValue) {
        this(label, "", true, 1, defaultValue);
    }

    public String getDescription() {
        return description;
    }

    public boolean isAllowAlpha() {
        return allowAlpha;
    }

    public int getSize() {
        return size;
    }

    @Override
    public void reset() {
        OneColor d = getDefaultValue();
        this.value = d == null ? null : d.copy();
    }
}
