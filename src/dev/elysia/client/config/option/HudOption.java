package dev.elysia.client.config.option;

import dev.elysia.client.gui.hud.Hud;

/**
 * HUD 选项。保存时会被 ModuleConfigStore 从模块节点摘出写入 hud.json。
 */
public class HudOption extends Option<Hud> {

    public HudOption(String label, Hud defaultValue) {
        super(label, defaultValue);
    }
}
