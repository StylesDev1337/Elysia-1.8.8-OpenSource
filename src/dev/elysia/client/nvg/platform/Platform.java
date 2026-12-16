package dev.elysia.client.nvg.platform;

/**
 * Minimal platform holder for the NanoVG renderer (MC 1.8.9 / LWJGL2).
 * No ServiceLoader, no config library dependency.
 */
public final class Platform {
    private static final GLPlatform GL = new GLPlatformImpl();
    private static final MousePlatform MOUSE = new MousePlatformImpl();

    private Platform() {}

    public static GLPlatform getGLPlatform() {
        return GL;
    }

    public static MousePlatform getMousePlatform() {
        return MOUSE;
    }
}
