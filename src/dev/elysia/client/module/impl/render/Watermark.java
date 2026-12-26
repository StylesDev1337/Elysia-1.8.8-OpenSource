package dev.elysia.client.module.impl.render;

import dev.elysia.client.config.option.HudOption;
import dev.elysia.client.gui.hud.impl.WatermarkHud;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.DefaultOpen;
import dev.elysia.client.module.Module;

/**
 * Watermark —— 只作为 HUD 开关 / 注册入口。
 * 实际渲染交给 {@link dev.elysia.client.gui.hud.impl.WatermarkHud}。
 */
@DefaultOpen
public class Watermark extends Module {
    public static final Watermark INSTANCE = new Watermark();

    public final HudOption hud = new HudOption("Watermark", new WatermarkHud(this));

    private Watermark() {
        super("Watermark", Category.RENDER);
        initialize();
    }
}