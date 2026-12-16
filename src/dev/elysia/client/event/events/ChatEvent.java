package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;
import net.minecraft.util.IChatComponent;

public class ChatEvent extends CancellableEvent {

    /**
     * Introduced in 1.8:
     * 0 : Standard Text Message
     * 1 : 'System' message, displayed as standard text.
     * 2 : 'Status' message, displayed above action bar, where song notifications are.
     */
    public final byte type;
    public IChatComponent message;
    private final String Message;

    public ChatEvent(byte type, IChatComponent message) {
        this.type = type;
        this.message = message;
        this.Message = message.getUnformattedText();
    }

    public String getMessage() {
        return Message;
    }

    @Override
    public boolean isCancellable() {
        return true;
    }
}
