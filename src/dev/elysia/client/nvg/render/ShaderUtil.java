package dev.elysia.client.nvg.render;

import net.minecraft.client.renderer.OpenGlHelper;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

import java.util.HashMap;
import java.util.Map;

/**
 * 极简 GLSL 着色器封装 —— 移植自 Tenacity 的
 * {@code dev.tenacity.utils.render.ShaderUtil}。
 *
 * <p>和 Tenacity 原版的区别：
 * <ul>
 *   <li>顶点着色器直接内嵌在类里，不再依赖资源包里的 {@code vertex.vsh}；</li>
 *   <li>编译 / 链接失败 <b>不抛异常</b>：打印一次日志后返回 {@link #isValid()} 为
 *       {@code false} 的实例，调用方据此退化到普通矩形，避免手机驱动不支持 GLSL
 *       时直接把客户端崩掉。</li>
 * </ul>
 */
public final class ShaderUtil {

    /** 与 Tenacity 的 vertex.vsh 一致的 GLSL 1.20 顶点着色器。 */
    private static final String VERTEX_SRC =
            "#version 120\n" +
            "void main() {\n" +
            "    gl_TexCoord[0] = gl_MultiTexCoord0;\n" +
            "    gl_Position = gl_ModelViewProjectionMatrix * gl_Vertex;\n" +
            "}\n";

    private final int programId;
    private final boolean valid;
    private final Map<String, Integer> uniformCache = new HashMap<String, Integer>();

    private ShaderUtil(int programId, boolean valid) {
        this.programId = programId;
        this.valid = valid;
    }

    /**
     * 用一段片元着色器源码创建程序（顶点着色器固定用内置的 GLSL 1.20 版本）。
     *
     * @param name         日志里用来区分是哪一个着色器
     * @param fragmentSrc  片元着色器源码（GLSL 1.20）
     */
    public static ShaderUtil create(String name, String fragmentSrc) {
        if (!OpenGlHelper.shadersSupported) {
            System.err.println("[Elysia] GLSL not supported, skip shader: " + name);
            return new ShaderUtil(0, false);
        }
        int program = 0;
        int vs = 0;
        int fs = 0;
        try {
            program = GL20.glCreateProgram();
            if (program == 0) {
                System.err.println("[Elysia] glCreateProgram failed: " + name);
                return new ShaderUtil(0, false);
            }
            vs = compile(name + ".vert", VERTEX_SRC, GL20.GL_VERTEX_SHADER);
            fs = compile(name + ".frag", fragmentSrc, GL20.GL_FRAGMENT_SHADER);
            if (vs == 0 || fs == 0) {
                cleanup(program, vs, fs);
                return new ShaderUtil(0, false);
            }
            GL20.glAttachShader(program, vs);
            GL20.glAttachShader(program, fs);
            GL20.glLinkProgram(program);
            if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == 0) {
                System.err.println("[Elysia] Shader link failed (" + name + "): "
                        + GL20.glGetProgramInfoLog(program, 4096));
                cleanup(program, vs, fs);
                return new ShaderUtil(0, false);
            }
            GL20.glDeleteShader(vs);
            GL20.glDeleteShader(fs);
            return new ShaderUtil(program, true);
        } catch (Throwable t) {
            System.err.println("[Elysia] Shader create failed (" + name + "): " + t);
            cleanup(program, vs, fs);
            return new ShaderUtil(0, false);
        }
    }

    private static int compile(String label, String src, int type) {
        int shader = GL20.glCreateShader(type);
        if (shader == 0) {
            System.err.println("[Elysia] glCreateShader failed: " + label);
            return 0;
        }
        GL20.glShaderSource(shader, src);
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0) {
            System.err.println("[Elysia] Shader compile failed (" + label + "): "
                    + GL20.glGetShaderInfoLog(shader, 4096));
            GL20.glDeleteShader(shader);
            return 0;
        }
        return shader;
    }

    private static void cleanup(int program, int vs, int fs) {
        try {
            if (vs != 0) GL20.glDeleteShader(vs);
            if (fs != 0) GL20.glDeleteShader(fs);
            if (program != 0) GL20.glDeleteProgram(program);
        } catch (Throwable ignored) {
        }
    }

    public boolean isValid() {
        return valid;
    }

    public int getProgramId() {
        return programId;
    }

    /** 绑定前记录当前 program，unbind 时还原，绝不粗暴 glUseProgram(0)。 */
    private int previousProgram;

    public void bind() {
        if (!valid) return;
        previousProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        GL20.glUseProgram(programId);
    }

    public void unbind() {
        if (!valid) return;
        GL20.glUseProgram(previousProgram);
    }

    private int uniform(String name) {
        Integer cached = uniformCache.get(name);
        if (cached != null) return cached.intValue();
        int loc = GL20.glGetUniformLocation(programId, name);
        uniformCache.put(name, Integer.valueOf(loc));
        return loc;
    }

    public void setUniform1f(String name, float v) {
        if (!valid) return;
        GL20.glUniform1f(uniform(name), v);
    }

    public void setUniform2f(String name, float x, float y) {
        if (!valid) return;
        GL20.glUniform2f(uniform(name), x, y);
    }

    public void setUniform3f(String name, float x, float y, float z) {
        if (!valid) return;
        GL20.glUniform3f(uniform(name), x, y, z);
    }

    public void setUniform4f(String name, float x, float y, float z, float w) {
        if (!valid) return;
        GL20.glUniform4f(uniform(name), x, y, z, w);
    }

    public void setUniform1i(String name, int v) {
        if (!valid) return;
        GL20.glUniform1i(uniform(name), v);
    }
}
