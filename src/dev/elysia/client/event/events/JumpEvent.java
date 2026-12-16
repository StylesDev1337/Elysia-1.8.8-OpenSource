package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;

public class JumpEvent extends CancellableEvent {
    private float motion;

    public JumpEvent(float motion) {
        this.motion = motion;
    }

    public float getMotion() {
        return motion;
    }

    public void setMotion(float motion) {
        this.motion = motion;
    }

    @Override
    public boolean isCancellable() {
        return true;
    }
}
