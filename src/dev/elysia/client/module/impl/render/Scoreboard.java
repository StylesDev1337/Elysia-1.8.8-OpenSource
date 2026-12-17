package dev.elysia.client.module.impl.render;

import cc.polyfrost.oneconfig.config.options.impl.HUD;
import dev.elysia.client.hud.impl.ScoreboardHud;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.Module;

public class Scoreboard extends Module {

    public static final Scoreboard INSTANCE = new Scoreboard();

    public final HUD hud = new HUD("Scoreboard", new ScoreboardHud(this));

    private Scoreboard() {
        super("Scoreboard", Category.RENDER);
        initialize();
    }
}