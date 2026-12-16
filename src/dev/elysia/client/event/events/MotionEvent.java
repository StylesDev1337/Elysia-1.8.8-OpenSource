package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;
import dev.elysia.client.event.EventState;

public class MotionEvent extends CancellableEvent {
    private final EventState state;

    public MotionEvent(EventState state) {
        this.state = state;
    }

    public EventState getState() {
        return state;
    }

    @Override
    public boolean isCancellable() {
        return false;
    }
}
