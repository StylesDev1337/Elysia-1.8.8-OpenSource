package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;

/**
 * Fired when a slot is clicked in a container GUI.
 *
 * <p>NOTE: Minecraft 1.8.8 has no {@code net.minecraft.inventory.ClickType} enum (added in 1.9),
 * so the click type is carried as the raw {@code int} used by the C0EPacketClickWindow packet:
 * 0 = PICKUP, 1 = QUICK_MOVE, 2 = SWAP, 3 = CLONE, 4 = THROW, 5 = QUICK_CRAFT, 6 = PICKUP_ALL.
 */
public class ClickWindowEvent extends CancellableEvent {
    private final int windowId;
    private final int slotId;
    private final int mouseButtonClicked;
    private final int type;

    public ClickWindowEvent(int windowId, int slotId, int mouseButtonClicked, int type) {
        this.windowId = windowId;
        this.slotId = slotId;
        this.mouseButtonClicked = mouseButtonClicked;
        this.type = type;
    }

    public int getWindowId() {
        return windowId;
    }

    public int getSlotId() {
        return slotId;
    }

    public int getMouseButtonClicked() {
        return mouseButtonClicked;
    }

    /** @return the raw click type int (see class javadoc for the 1.8.8 mapping). */
    public int getType() {
        return type;
    }

    @Override
    public boolean isCancellable() {
        return true;
    }
}
