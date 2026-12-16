package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;

public class UpdateEvent extends CancellableEvent {
    @Override
    public boolean isCancellable() {
        return false;
    }
}
