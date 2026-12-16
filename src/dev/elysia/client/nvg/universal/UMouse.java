package dev.elysia.client.nvg.universal;

import org.lwjgl.input.Mouse;

public class UMouse {
    public static final class Raw {
        public static double getX() {
            return Mouse.getX();
        }
        public static double getY() {
            return (double)UResolution.getWindowHeight() - (double)Mouse.getY() - 1.0;
        }
    }
}
