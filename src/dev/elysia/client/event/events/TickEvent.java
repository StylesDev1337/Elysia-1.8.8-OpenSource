package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;

public class TickEvent extends CancellableEvent {
    @Override
    public boolean isCancellable() {
        return false;
    }
}
