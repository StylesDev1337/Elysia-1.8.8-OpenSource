package dev.elysia.client.event.events;

import dev.elysia.client.event.CancellableEvent;

/** 键盘事件。注意：按下与松开都会发一次，用 {@link #isPressed()} 区分。 */
public class KeyEvent extends CancellableEvent {

    private final int key;
    private final boolean pressed;

    public KeyEvent(int key, boolean pressed) {
        this.key = key;
        this.pressed = pressed;
    }

    /** LWJGL key code。 */
    public int getKey() {
        return key;
    }

    /** true = 按下，false = 松开。 */
    public boolean isPressed() {
        return pressed;
    }

    @Override
    public boolean isCancellable() {
        return false;
    }
}
