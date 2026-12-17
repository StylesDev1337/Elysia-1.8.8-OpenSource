/*
 * OneConfig (Nature port) - LWJGL 2 bridge.
 *
 * The bundled LWJGL 3 nanovg natives resolve their OpenGL function pointers
 * through a JNI up-call to org.lwjgl.nanovg.NanoVGGLConfig.configGL(...),
 * which reflectively looks up a class named "org.lwjgl.opengl.GL" and asks it
 * for a FunctionProvider. Minecraft 1.8.9 runs on LWJGL 2, which has no such
 * class (LWJGL 2 uses org.lwjgl.opengl.GLContext instead).
 *
 * This tiny shim fills that gap: it exposes the two methods configGL looks
 * for and hands out a Lwjgl2FunctionProvider, which resolves GL functions
 * through LWJGL 2's GLContext. It is safe to place in this package because
 * LWJGL 2 never defines org.lwjgl.opengl.GL itself.
 */
package org.lwjgl.opengl;

import cc.polyfrost.oneconfig.internal.renderer.Lwjgl2FunctionProvider;
import org.lwjgl.system.FunctionProvider;

public final class GL {

    private static final Lwjgl2FunctionProvider PROVIDER = new Lwjgl2FunctionProvider();

    private GL() {
    }

    /**
     * Called by NanoVGGLConfig.configGL only to verify that a GL context is
     * current; LWJGL 2 keeps its capabilities on GLContext, so we simply
     * return the provider as a non-null placeholder.
     */
    public static Object getCapabilities() {
        return PROVIDER;
    }

    /** Returns the LWJGL 2 based function provider used by nanovg. */
    public static FunctionProvider getFunctionProvider() {
        return PROVIDER;
    }
}
