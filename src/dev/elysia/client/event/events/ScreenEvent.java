package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;
import net.minecraft.client.gui.GuiScreen;

public class ScreenEvent extends CancellableEvent {
    private final GuiScreen guiScreen;

    public ScreenEvent(GuiScreen guiScreen) {
        this.guiScreen = guiScreen;
    }

    public GuiScreen getGuiScreen() {
        return guiScreen;
    }

    @Override
    public boolean isCancellable() {
        return true;
    }
}
