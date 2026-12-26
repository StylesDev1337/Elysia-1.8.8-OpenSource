package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;
import net.minecraft.entity.Entity;

public class EntityMovementEvent extends CancellableEvent {
    private final Entity entity;

    public EntityMovementEvent(Entity entity) {
        this.entity = entity;
    }

    public Entity getEntity() {
        return entity;
    }

    @Override
    public boolean isCancellable() {
        return false;
    }
}
