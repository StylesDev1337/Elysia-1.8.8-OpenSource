package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;

public class MoveEvent extends CancellableEvent {
    private final double x;
    private final double y;
    private final double z;
    private boolean isSafeWalk;

    public MoveEvent(double x, double y, double z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public double getX() {
        return x;
    }

    public double getY() {
        return y;
    }

    public double getZ() {
        return z;
    }

    public void setSafeWalk(boolean safeWalk) {
        isSafeWalk = safeWalk;
    }

    public boolean isSafeWalk() {
        return isSafeWalk;
    }

    @Override
    public boolean isCancellable() {
        return true;
    }
}
