package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;

public class MouseEvent extends CancellableEvent {
    private final int button;
    private final int state;

    public MouseEvent(int button, int state) {
        this.button = button;
        this.state = state;
    }

    public int getButton() {
        return button;
    }

    public int getState() {
        return state;
    }

    @Override
    public boolean isCancellable() {
        return false;
    }
}
