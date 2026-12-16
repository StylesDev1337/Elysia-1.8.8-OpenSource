package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;
import dev.elysia.client.event.PacketType;
import net.minecraft.network.Packet;

/**
 * Packet event posted before {@link PacketEvent} so listeners can rewrite the packet before anyone
 * downstream looks at it. Cancelling it drops the packet.
 */
public class HigherPacketEvent extends CancellableEvent {
    private final PacketType type;
    private Packet<?> packet;

    public HigherPacketEvent(PacketType type, Packet<?> packet) {
        this.type = type;
        this.packet = packet;
    }

    public PacketType getType() {
        return type;
    }

    public Packet<?> getPacket() {
        return packet;
    }

    public void setPacket(Packet<?> packet) {
        this.packet = packet;
    }

    @Override
    public boolean isCancellable() {
        return true;
    }
}
