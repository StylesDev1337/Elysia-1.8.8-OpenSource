package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;
import net.minecraft.client.multiplayer.WorldClient;

public class WorldEvent extends CancellableEvent {
    private final WorldClient worldClient;

    public WorldEvent(WorldClient worldClient) {
        this.worldClient = worldClient;
    }

    public WorldClient getWorldClient() {
        return worldClient;
    }

    @Override
    public boolean isCancellable() {
        return false;
    }
}
