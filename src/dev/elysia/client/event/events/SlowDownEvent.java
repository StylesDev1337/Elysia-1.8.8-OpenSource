package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;

public class SlowDownEvent extends CancellableEvent {
    private float strafe;
    private float forward;

    public SlowDownEvent(float strafe, float forward) {
        this.strafe = strafe;
        this.forward = forward;
    }

    public float getStrafe() {
        return strafe;
    }

    public void setStrafe(float strafe) {
        this.strafe = strafe;
    }

    public float getForward() {
        return forward;
    }

    public void setForward(float forward) {
        this.forward = forward;
    }

    @Override
    public boolean isCancellable() {
        return false;
    }
}
