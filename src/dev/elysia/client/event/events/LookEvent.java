package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;
import dev.elysia.client.util.rotation.Rotation;

public class LookEvent extends CancellableEvent {
    private Rotation rotation;

    public LookEvent(Rotation rotation) {
        this.rotation = rotation;
    }

    public Rotation getRotation() {
        return rotation;
    }

    public void setRotation(Rotation rotation) {
        this.rotation = rotation;
    }

    @Override
    public boolean isCancellable() {
        return false;
    }
}
