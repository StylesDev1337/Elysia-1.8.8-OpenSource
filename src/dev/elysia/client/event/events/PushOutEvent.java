package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;

public class PushOutEvent extends CancellableEvent {
    @Override
    public boolean isCancellable() {
        return true;
    }
}
