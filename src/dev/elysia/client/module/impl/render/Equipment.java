package dev.elysia.client.module.impl.render;

import dev.elysia.client.config.option.HudOption;
import dev.elysia.client.gui.hud.impl.EquipmentHud;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;

public class Equipment extends Module {
    public static final Equipment INSTANCE = new Equipment();

    public final HudOption hud = new HudOption("Equipment", new EquipmentHud(this));

    protected Equipment() {
        super("Equipment", Category.RENDER);
        initialize();
    }
}