package dev.elysia.client.event.events.client;

import dev.elysia.client.event.CancellableEvent;

public class FailReduceKBEvent extends CancellableEvent {
    @Override
    public boolean isCancellable() {
        return false;
    }
}
