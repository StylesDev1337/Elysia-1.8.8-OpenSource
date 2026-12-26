package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;
import dev.elysia.client.event.PacketType;
import net.minecraft.network.Packet;

/**
 * A packet the client is about to send or has just received. Cancelling it drops the packet; the
 * network code checks {@link #isCancelled()} right after posting it.
 */
public class PacketEvent extends CancellableEvent {
    private final PacketType type;
    private final Packet<?> packet;

    public PacketEvent(PacketType type, Packet<?> packet) {
        this.type = type;
        this.packet = packet;
    }

    public PacketType getType() {
        return type;
    }

    public Packet<?> getPacket() {
        return packet;
    }

    @Override
    public boolean isCancellable() {
        return true;
    }
}
