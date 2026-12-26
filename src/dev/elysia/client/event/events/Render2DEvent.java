package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;
import net.minecraft.client.gui.ScaledResolution;

public class Render2DEvent extends CancellableEvent {
    private final ScaledResolution sr;
    private final float partialTicks;

    public Render2DEvent(ScaledResolution sr, float partialTicks) {
        this.sr = sr;
        this.partialTicks = partialTicks;
    }

    public ScaledResolution getSr() {
        return sr;
    }

    public float getPartialTicks() {
        return partialTicks;
    }

    @Override
    public boolean isCancellable() {
        return false;
    }
}
