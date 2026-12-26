package dev.elysia.client.module.impl.render;

import dev.elysia.client.event.Event;
import dev.elysia.client.event.events.UpdateEvent;
import dev.elysia.client.module.Category;
import dev.elysia.client.module.DefaultOpen;
import dev.elysia.client.module.Module;

/**
 * @author Z0ne
 * @date 2026/12/17
 */
@DefaultOpen
public class FullBright extends Module {
    public static final FullBright INSTANCE = new FullBright();

    protected FullBright() {
        super("FullBright", Category.RENDER);
        initialize();
    }

    @Event
    public void onUpdate(UpdateEvent e) {
        if (canBegin()) {
            mc.gameSettings.gammaSetting = 1000f;
        }
    }
}