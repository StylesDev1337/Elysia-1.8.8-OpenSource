package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;
import dev.elysia.client.event.EventState;
import net.minecraft.entity.Entity;

public class AttackEvent extends CancellableEvent {
    private final Entity targetEntity;
    private final EventState state;

    public AttackEvent(Entity targetEntity, EventState state) {
        this.targetEntity = targetEntity;
        this.state = state;
    }

    public Entity getTargetEntity() {
        return targetEntity;
    }

    public EventState getState() {
        return state;
    }

    @Override
    public boolean isCancellable() {
        return true;
    }
}
