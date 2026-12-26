package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;

public class SendMessageEvent extends CancellableEvent {
    private String message;

    public SendMessageEvent(String message) {
        this.message = message;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    @Override
    public boolean isCancellable() {
        return true;
    }
}
