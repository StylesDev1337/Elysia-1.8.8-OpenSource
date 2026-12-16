package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;

public class PlaceEvent extends CancellableEvent {

    private boolean shouldRightClick;
    private int slot;

    public PlaceEvent(final int slot) {
        this.slot = slot;
    }

    public int getSlot() {
        return this.slot;
    }

    public void setSlot(final int slot) {
        this.slot = slot;
    }

    public boolean isShouldRightClick() {
        return this.shouldRightClick;
    }

    public void setShouldRightClick(final boolean shouldRightClick) {
        this.shouldRightClick = shouldRightClick;
    }

    @Override
    public boolean isCancellable() {
        return true;
    }
}
