package dev.elysia.client.module.impl.render;

import dev.elysia.client.config.option.HudOption;
import dev.elysia.client.gui.hud.impl.ScoreboardHud;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;

public class Scoreboard extends Module {

    public static final Scoreboard INSTANCE = new Scoreboard();

    public final HudOption hud = new HudOption("Scoreboard", new ScoreboardHud(this));

    private Scoreboard() {
        super("Scoreboard", Category.RENDER);
        initialize();
    }
}