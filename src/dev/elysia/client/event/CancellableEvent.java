package dev.elysia.client.event;

/**
 * Base class for every Hazel event, ported from Flora-Legacy's event system.
 *
 * <p>Sub-events extend this class and inherit the cancellable contract: a listener can call
 * {@link #setCancelled(boolean)} to stop propagation, and the event bus / MC hook checks
 * {@link #isCancelled()} afterwards. This is the Hazel-adapted replacement for Flora's
 * {@code dev.flora.client.event.Event} (renamed to avoid clashing with Hazel's
 * {@code @Event} listener annotation).
 */
public abstract class CancellableEvent {

    private boolean cancelled = false;

    /** @return true if listeners are allowed to cancel this event. */
    public boolean isCancellable() {
        return true;
    }

    public void setCancelled(boolean cancelled) {
        if (!isCancellable()) {
            throw new UnsupportedOperationException(
                    "Event " + getClass().getSimpleName() + " is not cancellable");
        }
        this.cancelled = cancelled;
    }

    public boolean isCancelled() {
        return cancelled;
    }
}
