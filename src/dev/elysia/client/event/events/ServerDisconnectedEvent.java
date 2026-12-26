package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;
import net.minecraft.util.IChatComponent;

public class ServerDisconnectedEvent extends CancellableEvent {
    private final IChatComponent reason;

    public ServerDisconnectedEvent(IChatComponent reason) {
        this.reason = reason;
    }

    public IChatComponent getReason() {
        return reason;
    }

    @Override
    public boolean isCancellable() {
        return true;
    }
}
