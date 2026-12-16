package dev.elysia.client.nvg.platform;

/** Minimal mouse platform abstraction for the NanoVG renderer. */
public interface MousePlatform {
    double getMouseX();
    double getMouseY();
    double getDWheel();
    double getMouseDX();
    double getMouseDY();
    int getButtonState(int button);
    boolean isButtonDown(int button);
}
