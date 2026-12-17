package dev.elysia.client.module.impl.render;

import cc.polyfrost.oneconfig.config.options.impl.HUD;
import dev.elysia.client.hud.impl.EquipmentHud;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;

public class Equipment extends Module {
    public static final Equipment INSTANCE = new Equipment();

    public final HUD hud = new HUD("Equipment", new EquipmentHud(this));

    protected Equipment() {
        super("Equipment", Category.RENDER);
        initialize();
    }
}