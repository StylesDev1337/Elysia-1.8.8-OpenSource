package dev.elysia.client.nvg.platform;

import org.lwjgl.input.Mouse;

/** MC 1.8.9 / LWJGL2 mouse platform implementation for the NanoVG renderer. */
public class MousePlatformImpl implements MousePlatform {

    @Override
    public double getMouseX() {
        return Mouse.getX();
    }

    @Override
    public double getMouseY() {
        return Mouse.getY();
    }

    @Override
    public double getDWheel() {
        return Mouse.getDWheel() * 20;
    }

    @Override
    public double getMouseDX() {
        return Mouse.getDX();
    }

    @Override
    public double getMouseDY() {
        return Mouse.getDY();
    }

    @Override
    public int getButtonState(int button) {
        return isButtonDown(button) ? 1 : 0;
    }

    @Override
    public boolean isButtonDown(int button) {
        return Mouse.isButtonDown(button);
    }
}
