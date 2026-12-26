package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;

public class YawUpdateEvent extends CancellableEvent {

    private float yaw;

    public YawUpdateEvent(float yaw) {
        this.yaw = yaw;
    }

    public float getYaw() {
        return yaw;
    }

    public void setYaw(float yaw) {
        this.yaw = yaw;
    }

    @Override
    public boolean isCancellable() {
        return false;
    }
}
