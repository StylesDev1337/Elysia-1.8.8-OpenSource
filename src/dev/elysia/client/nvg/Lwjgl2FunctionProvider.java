/*
 * Taken from LWJGLTwoPointFive under The Unlicense
 * <a href="https://github.com/DJtheRedstoner/LWJGLTwoPointFive/blob/master/LICENSE/">https://github.com/DJtheRedstoner/LWJGLTwoPointFive/blob/master/LICENSE/</a>
 * (same bridge OneConfig / Elysia uses for MC <= 1.12)
 */
package dev.elysia.client.nvg;

import org.lwjgl.system.FunctionProvider;

import java.lang.reflect.Method;
import java.nio.ByteBuffer;

/**
 * 把 lwjgl3 的 FunctionProvider 桥接到 lwjgl2 的 GLContext 上：
 * NanoVG 初始化时通过 org.lwjgl.opengl.GL（桥接类）拿到本实例，
 * 再用反射调用 lwjgl2 的 GLContext.getFunctionAddress(String) 解析
 * GL 函数指针 —— 这样 NanoVG 就能画在 MC 1.8.9 的 lwjgl2 上下文上。
 */
public class Lwjgl2FunctionProvider implements FunctionProvider {
    private static final Class<?> GL_CONTEXT;
    private final Method getFunctionAddress;

    static {
        try {
            GL_CONTEXT = Class.forName("org.lwjgl.opengl.GLContext", true, Lwjgl2FunctionProvider.class.getClassLoader());
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    public Lwjgl2FunctionProvider() {
        try {
            getFunctionAddress = GL_CONTEXT.getDeclaredMethod("getFunctionAddress", String.class);
            getFunctionAddress.setAccessible(true);
        } catch (ReflectiveOperationException exception) {
            throw new RuntimeException("Error initializing LWJGL2FunctionProvider", exception);
        }
    }

    @Override
    public long getFunctionAddress(CharSequence functionName) {
        try {
            return (long) getFunctionAddress.invoke(
                    null,
                    functionName.toString()
            );
        } catch (ReflectiveOperationException exception) {
            throw new RuntimeException(exception);
        }
    }

    @Override
    public long getFunctionAddress(ByteBuffer byteBuffer) {
        throw new UnsupportedOperationException(
                "LWJGL 2 does not support this method"
        );
    }
}
