package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;
import net.minecraft.client.gui.ScaledResolution;

public class RenderInGameEvent extends CancellableEvent {
    public final ScaledResolution scaledResolution;
    public final float partialTicks;
    public final Type type;

    public RenderInGameEvent(ScaledResolution scaledResolution, final float partialTicks, Type type) {
        this.scaledResolution = scaledResolution;
        this.partialTicks = partialTicks;
        this.type = type;
    }

    @Override
    public boolean isCancellable() {
        return true;
    }

    public enum Type {
        None,
        ExpBar,
        PlayerStats,
        Hotbar
    }
}
