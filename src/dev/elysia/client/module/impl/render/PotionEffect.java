package dev.elysia.client.module.impl.render;

import dev.elysia.client.config.option.HudOption;
import dev.elysia.client.gui.hud.impl.PotionHud;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.DefaultOpen;
import dev.elysia.client.module.Module;

/**
 * PotionEffect —— 只作为 HUD 开关/注册入口。
 * 实际渲染交给 {@link dev.elysia.client.gui.hud.impl.PotionHud}。
 */
@DefaultOpen
public class PotionEffect extends Module {
    public static final PotionEffect INSTANCE = new PotionEffect();

    public final HudOption hud = new HudOption("PotionEffect", new PotionHud(this));

    protected PotionEffect() {
        super("PotionEffect", Category.RENDER);
        initialize();
    }
}