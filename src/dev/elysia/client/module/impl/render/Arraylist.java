package dev.elysia.client.module.impl.render;

import dev.elysia.client.config.option.HudOption;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.DefaultOpen;
import dev.elysia.client.module.Module;
import dev.elysia.client.gui.hud.impl.ArraylistHud;
import dev.elysia.client.module.setting.Dropdown;
import dev.elysia.client.module.setting.Slider;
import dev.elysia.client.module.setting.Switch;

/**
 * Arraylist 设置模块（模块即 OneConfig.Config）。
 */
@DefaultOpen
public class Arraylist extends Module {

    public static final Arraylist INSTANCE = new Arraylist();

    public final Dropdown arrayFont = new Dropdown("Font", "Space Grotesk",
            "Space Grotesk", "Space Grotesk Bold", "Mono");
    public final Slider arraySize = new Slider("Size", 12f, 8f, 20f, 0.5f);
    /** 不显示 Render 分类的模块。 */
    public final Switch arrayNoRender = new Switch("No Render Modules", true);
    public final Switch arrayLowercase = new Switch("Lowercase", false);

    public final HudOption hud = new HudOption("Arraylist", new ArraylistHud(this));

    protected Arraylist() {
        super("Arraylist", Category.RENDER);
        initialize();
    }
}