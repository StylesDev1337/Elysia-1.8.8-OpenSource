package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;

public class Render3DEvent extends CancellableEvent {
    private final float partialTicks;

    public Render3DEvent(float partialTicks) {
        this.partialTicks = partialTicks;
    }

    public float getPartialTicks() {
        return partialTicks;
    }

    @Override
    public boolean isCancellable() {
        return false;
    }
}
