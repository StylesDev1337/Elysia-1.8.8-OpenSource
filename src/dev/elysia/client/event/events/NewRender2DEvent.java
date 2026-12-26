package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;
import net.minecraft.client.gui.ScaledResolution;

public class NewRender2DEvent extends CancellableEvent {
    private final float partialTicks;
    private final ScaledResolution scaledResolution;

    public NewRender2DEvent(float partialTicks, ScaledResolution scaledResolution) {
        this.partialTicks = partialTicks;
        this.scaledResolution = scaledResolution;
    }

    public ScaledResolution getScaledResolution() {
        return scaledResolution;
    }

    public float getPartialTicks() {
        return partialTicks;
    }

    @Override
    public boolean isCancellable() {
        return false;
    }
}
