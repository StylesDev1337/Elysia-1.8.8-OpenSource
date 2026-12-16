package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;

public class TextEvent extends CancellableEvent {
    private String text;

    public TextEvent(String text) {
        this.text = text;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    @Override
    public boolean isCancellable() {
        return false;
    }
}
